package io.newstoon.collection.policy;

import com.sun.net.httpserver.HttpServer;
import io.newstoon.persistence.Article;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.SocketException;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Objects;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static io.newstoon.collection.policy.PolicyBriefingException.Reason.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class PolicyBriefingClientTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 9);
    private final AtomicReference<String> query = new AtomicReference<>();
    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"sample+/key==", "sample%2B%2Fkey%3D%3D"})
    void mapsDailyResponseAndEncodesKeyOnce(String key) throws IOException {
        var client = new PolicyBriefingClient(key, endpoint(200, sample()));
        var articles = client.fetch(DAY);
        assertEquals("startDate=20261209&endDate=20261209&serviceKey=sample%2B%2Fkey%3D%3D", query.get());
        assertEquals(2, articles.size());
        assertEquals(new Article("POLICY_BRIEFING", "148977599", "14", "KO",
                "2036년 폐기물 순환이용률 82.1%로…매립률은 절반으로 낮춘다",
                "순환이용률 목표는 82.1%다. 계획 & 추진 일정", "기후에너지환경부", null, DAY,
                "https://www.korea.kr/news/policyNewsView.do?newsId=148977599&call_from=openData",
                "KOGL_1", "https://www.kogl.or.kr/info/licenseType1.do"), articles.getFirst());
        assertEquals("대한민국 정책브리핑", articles.getLast().publisher());
        assertEquals("기준 < 10 & 조건 > 2", articles.getLast().body());
    }

    @Test
    void missingOrMalformedKeyFailsBeforeSending() throws IOException {
        URI uri = endpoint(200, sample());
        var missing = new PolicyBriefingClient("  ", uri);
        var malformed = new PolicyBriefingClient("bad%", uri);
        assertEquals(MISSING_KEY, assertThrows(PolicyBriefingException.class, () -> missing.fetch(DAY)).reason());
        assertEquals(INVALID_KEY, assertThrows(PolicyBriefingException.class, () -> malformed.fetch(DAY)).reason());
        assertNull(query.get());
    }

    @ParameterizedTest(name = "본문 수신 중 요청 취소 (호출 스레드 인터럽트 = {0})")
    @ValueSource(booleans = {false, true})
    void cancelsIncompleteResponse(boolean interrupt) throws Exception {
        // 소켓에서 직접 연결 종료를 관찰해 호출자만 대기에서 풀리는 경우도 검출한다.
        try (var listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            listener.setSoTimeout(5000);
            URI uri = URI.create("http://127.0.0.1:" + listener.getLocalPort() + "/policyNewsList2");
            var client = new PolicyBriefingClient("private-key", uri, Duration.ofSeconds(interrupt ? 20 : 2));
            var fetch = new FutureTask<>(() -> {
                var error = assertThrows(PolicyBriefingException.class, () -> client.fetch(DAY));
                assertEquals(interrupt, Thread.currentThread().isInterrupted());
                return error;
            });
            var caller = Thread.startVirtualThread(fetch);
            try (var connection = listener.accept()) {
                connection.setSoTimeout(5000);
                var input = new BufferedReader(new InputStreamReader(connection.getInputStream(), UTF_8));
                String header;
                do {
                    header = input.readLine();
                    assertNotNull(header, "요청 헤더를 받기 전에 연결이 닫혔습니다.");
                } while (!header.isEmpty());
                var output = connection.getOutputStream();
                output.write("HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\n<response>".getBytes(UTF_8));
                output.flush();
                if (interrupt) {
                    caller.interrupt();
                }

                var error = fetch.get(5, TimeUnit.SECONDS);
                assertEquals(REQUEST_FAILED, error.reason());
                assertFalse(error.getMessage().contains("private-key"));
                assertNull(error.getCause());
                try {
                    assertEquals(-1, input.read());
                } catch (SocketException reset) {
                    // 플랫폼에 따라 클라이언트의 취소가 EOF 대신 연결 재설정으로 전달된다.
                }
            } finally {
                fetch.cancel(true);
            }
        }
    }

    @Test
    void httpFailureDoesNotExposeKeyOrResponseBody() throws IOException {
        var client = new PolicyBriefingClient("private-key", endpoint(503, "echo private-key"));
        var error = assertThrows(PolicyBriefingException.class, () -> client.fetch(DAY));
        assertEquals(API_ERROR, error.reason());
        assertTrue(error.getMessage().contains("503"));
        assertFalse(error.getMessage().contains("private-key"));
        assertNull(error.getCause());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<response><header><resultCode>30</resultCode><resultMsg>private-key</resultMsg></header></response>",
            "<OpenAPI_ServiceResponse><cmmMsgHeader><returnReasonCode>30</returnReasonCode></cmmMsgHeader></OpenAPI_ServiceResponse>"
    })
    void apiFailureWithHttpSuccessIsNotAnEmptyFeed(String xml) throws IOException {
        var client = new PolicyBriefingClient("private-key", endpoint(200, xml));
        var error = assertThrows(PolicyBriefingException.class, () -> client.fetch(DAY));
        assertEquals(API_ERROR, error.reason());
        assertFalse(error.getMessage().contains("private-key"));
    }

    @Test
    void emptyDayIsValid() {
        var xml = "<response><header><resultCode>0</resultCode></header><body/></response>";
        assertTrue(PolicyBriefingXml.parse(xml.getBytes(UTF_8)).isEmpty());
    }

    @Test
    void onlyConfirmedTypeOneIsEligible() throws IOException {
        String xml = sample().replace("<KoglType>1</KoglType>", "<KoglType>2</KoglType>");
        assertEquals(1, PolicyBriefingXml.parse(xml.getBytes(UTF_8)).size());
        xml = xml.replace("<KoglType><![CDATA[1]]></KoglType>", "");
        assertTrue(PolicyBriefingXml.parse(xml.getBytes(UTF_8)).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"<response>", "<response><body/></response>",
            "<response><header><resultCode>0</resultCode></header></response>",
            "<!DOCTYPE response><response><header><resultCode>0</resultCode></header><body/></response>"})
    void rejectsMalformedOrUnsafeXml(String xml) {
        assertInvalid(xml);
    }

    @ParameterizedTest
    @ValueSource(strings = {"<items><item/></items>", "unexpected error"})
    void unexpectedBodyIsNotAnEmptyDay(String body) {
        assertInvalid("<response><header><resultCode>0</resultCode></header><body>" + body + "</body></response>");
    }

    @Test
    void rejectsBrokenArticleInsteadOfInventingSourceDetails() throws IOException {
        String xml = sample();
        assertInvalid(xml.replace("<NewsItemId>148977570</NewsItemId>", ""));
        assertInvalid(xml.replace("<ContentsType>T</ContentsType>", "<ContentsType>X</ContentsType>"));
        assertInvalid(xml.replace("<ModifyId>14</ModifyId>", "<ModifyId>0</ModifyId>"));
        assertInvalid(xml.replace("12/09/2026", "02/30/2026"));
        assertInvalid(xml.replace("newsId=148977599", "newsId=1"));
        assertInvalid(xml.replace("www.korea.kr", "example.org"));
        assertInvalid(xml.replace("기준 < 10 & 조건 > 2", "  "));
        assertInvalid(xml.replace("기준 < 10 & 조건 > 2", "<img src='photo.jpg'>")
                .replace("<ContentsType>T", "<ContentsType>H"));
    }

    private static void assertInvalid(String xml) {
        var error = assertThrows(PolicyBriefingException.class, () -> PolicyBriefingXml.parse(xml.getBytes(UTF_8)));
        assertEquals(INVALID_RESPONSE, error.reason());
    }

    private static String sample() throws IOException {
        try (var stream = PolicyBriefingClientTest.class.getResourceAsStream("/policy/response.xml")) {
            return new String(Objects.requireNonNull(stream).readAllBytes(), UTF_8);
        }
    }

    private URI endpoint(int status, String body) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/policyNewsList2", exchange -> {
            try (exchange) {
                query.set(exchange.getRequestURI().getRawQuery());
                byte[] bytes = body.getBytes(UTF_8);
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/policyNewsList2");
    }
}
