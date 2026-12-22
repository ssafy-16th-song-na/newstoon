package io.newstoon.seed;

import com.sun.net.httpserver.HttpServer;
import io.newstoon.NewsToonApplication;
import io.newstoon.rag.EvidenceImporter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.Banner;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static io.newstoon.seed.SeedExample.*;
import static org.junit.jupiter.api.Assertions.*;

class GmsChatApiTest {
    @TempDir Path temp;
    private HttpServer provider;
    private ConfigurableApplicationContext app;
    private HttpClient client;
    private URI base;
    private String policyId;
    private final List<JsonNode> requests = new CopyOnWriteArrayList<>();
    private final List<String> authHeaders = new CopyOnWriteArrayList<>();
    private final AtomicInteger statusCode = new AtomicInteger(200);
    private final AtomicReference<String> replyContent = new AtomicReference<>("");

    private void start() throws IOException {
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/chat/completions", exchange -> {
            authHeaders.add(exchange.getRequestHeaders().getFirst("Authorization"));
            var raw = exchange.getRequestBody().readAllBytes();
            requests.add(JSON.readTree(raw));
            int code = statusCode.get();
            if (code != 200) {
                var body = "{\"error\":\"internal-secret-detail\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(code, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
                return;
            }
            var response = Map.of(
                    "id", "chatcmpl-test",
                    "object", "chat.completion",
                    "model", "gpt-4o-mini",
                    "choices", List.of(Map.of(
                            "index", 0,
                            "message", Map.of("role", "assistant", "content", replyContent.get()),
                            "finish_reason", "stop")),
                    "usage", Map.of("prompt_tokens", 120, "completion_tokens", 30, "total_tokens", 150)
            );
            var body = JSON.writeValueAsBytes(response);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        provider.start();
        var endpoint = "http://127.0.0.1:" + provider.getAddress().getPort();
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        app = new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).bannerMode(Banner.Mode.OFF)
                .properties("logging.level.root=WARN", "spring.config.location=classpath:/,classpath:/config/")
                .run("--server.port=0",
                        "--NEWSTOON_UPLOAD_ROOT=" + temp.resolve("uploads"),
                        "--NEWSTOON_CHAT_ENABLED=true",
                        "--NEWSTOON_CHAT_PROVIDER=OPENAI_COMPATIBLE",
                        "--NEWSTOON_CHAT_BASE_URL=" + endpoint,
                        "--NEWSTOON_CHAT_API_KEY=test-gms-chat-key",
                        "--NEWSTOON_CHAT_MODEL=gpt-4o-mini",
                        "--NEWSTOON_CHAT_OUTPUT_PARAMETER=MAX_TOKENS");
        base = URI.create("http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port"));
        client = HttpClient.newHttpClient();

        var seed = temp.resolve("seed");
        forEvidence(seed);
        var report = app.getBean(SeedImporter.class).run(seed);
        assertEquals(2, report.count(SeedImporter.Status.IMPORTED), report::summary);
        var db = app.getBean(JdbcTemplate.class);
        policyId = db.queryForObject(
                "SELECT n.toon_id FROM newstoon n JOIN article a ON a.article_id = n.article_id WHERE a.source_provider='POLICY_BRIEFING'",
                String.class);
        var evidence = temp.resolve("evidence.json");
        Files.write(evidence, JSON.writeValueAsBytes(resource("/contracts/rag/evidence.json")));
        assertEquals(4, app.getBean(EvidenceImporter.class).run(evidence).inserted());
    }

    @AfterEach
    void stop() {
        if (client != null) client.close();
        if (app != null) app.close();
        if (provider != null) provider.stop(0);
    }

    private JsonNode post(String id, String question, int expectedStatus) throws Exception {
        var req = HttpRequest.newBuilder(base.resolve("/api/toons/" + id + "/chat"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(Map.of("question", question))))
                .build();
        var res = client.send(req, HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(expectedStatus, res.statusCode());
        return JSON.readTree(res.body());
    }

    @Test
    void suggestionsReportGmsModeWithoutSendingAQuestion() throws Exception {
        start();
        var request = HttpRequest.newBuilder(base.resolve("/api/toons/" + policyId + "/chat/suggestions"))
                .timeout(Duration.ofSeconds(10)).GET().build();
        var response = client.send(request, HttpResponse.BodyHandlers.discarding());
        assertEquals(200, response.statusCode());
        assertEquals("GMS", response.headers().firstValue("X-NewsToon-Chat-Mode").orElseThrow());
        assertTrue(requests.isEmpty());
    }

    @Test
    void sendsArticleContextAndPassagesToGmsAndRenumbersCitations() throws Exception {
        start();
        // 자연어 질문("언제부터 시작이야?")처럼 본문과 표현이 달라도 기사 본문과 근거 문단을 함께 전달한다.
        replyContent.set("EU에서는 제품이나 포장의 코드를 스캔해 확인할 수 있으며 [2], 한국에서는 수리 업체에 부품 정보를 제공할 계획입니다 [1] [99].");

        var result = post(policyId, "언제부터 시작이야?", 200);
        assertEquals(policyId, result.path("toonId").asString());
        assertEquals("ANSWERED", result.path("status").asString());
        assertEquals("GMS", result.path("answerType").asString());
        assertEquals("EU에서는 제품이나 포장의 코드를 스캔해 확인할 수 있으며 [1], 한국에서는 수리 업체에 부품 정보를 제공할 계획입니다 [2].",
                result.path("answer").asString());
        assertEquals(2, result.path("citations").size());
        assertEquals(1, result.at("/citations/0/number").asInt());
        assertEquals(2, result.at("/citations/1/number").asInt());
        assertNotEquals(result.at("/citations/0/passageId").asString(), result.at("/citations/1/passageId").asString());

        assertEquals(1, requests.size());
        assertEquals("Bearer test-gms-chat-key", authHeaders.getFirst());
        var payload = requests.getFirst();
        assertEquals("gpt-4o-mini", payload.path("model").asString());
        var userPrompt = payload.at("/messages/1/content").asString();
        assertTrue(userPrompt.contains("[기사 본문]"));
        assertTrue(userPrompt.contains("[연결된 근거 자료]"));
        assertTrue(userPrompt.contains("[1]"));
        assertTrue(userPrompt.contains("[2]"));
        assertTrue(userPrompt.contains("언제부터 시작이야?"));
    }

    @Test
    void allowsBackgroundExplanationWithoutCitationsAndBlocksMissingToonBeforeCallingGms() throws Exception {
        start();
        var missing = post("999", "배경이 뭔가요?", 404);
        assertEquals("TOON_NOT_FOUND", missing.path("code").asString());
        assertEquals(0, requests.size());

        replyContent.set("기사에 직접 언급된 내용은 아니지만, 배경을 설명하면 디지털제품여권은 유럽연합의 순환경제 정책에서 도입된 제도입니다.");
        var result = post(policyId, "이 제도가 왜 등장한 거야?", 200);
        assertEquals("ANSWERED", result.path("status").asString());
        assertEquals("GMS", result.path("answerType").asString());
        assertTrue(result.path("citations").isArray() && result.path("citations").isEmpty());
        assertTrue(result.path("answer").asString().contains("순환경제"));
    }

    @Test
    void returns502WithoutLeakingSecretsWhenGmsFailsOrReturnsEmpty() throws Exception {
        start();
        statusCode.set(503);
        var failed = post(policyId, "요약해 줘", 502);
        assertEquals("AI_UNAVAILABLE", failed.path("code").asString());
        assertFalse(failed.toString().contains("internal-secret-detail"));
        assertFalse(failed.toString().contains("test-gms-chat-key"));

        statusCode.set(200);
        replyContent.set("   ");
        var empty = post(policyId, "요약해 줘", 502);
        assertEquals("AI_UNAVAILABLE", empty.path("code").asString());
    }
}
