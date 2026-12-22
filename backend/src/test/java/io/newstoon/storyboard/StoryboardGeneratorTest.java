package io.newstoon.storyboard;

import com.sun.net.httpserver.HttpServer;
import io.newstoon.ai.AiException;
import io.newstoon.ai.GenerationPolicy.Run;
import io.newstoon.ai.GenerationTestSupport;
import io.newstoon.collection.ArticleDecision;
import io.newstoon.persistence.Article;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static io.newstoon.storyboard.StoryboardException.Reason.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class StoryboardGeneratorTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final List<String> CAST = List.of("MINJI", "MARKET_GUIDE");
    private static final String GMS_PATH = "/gmsapi/api.openai.com/v1";
    private final StoryboardGenerator generator = new StoryboardGenerator();
    private final AtomicInteger calls = new AtomicInteger();
    private volatile String requestTarget;
    private volatile String authorization;
    private final AtomicReference<JsonNode> sent = new AtomicReference<>();
    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/v1", GMS_PATH})
    void callsSpringAiWithSeparateInstructionsAndReturnsCitedPolicyCuts(String basePath) throws IOException {
        JsonNode sample = read("/comic-generation/examples/onnuri.json");
        var source = sample.at("/request/article");
        String body = source.get("evidence").valueStream().map(e -> e.get("text").asString())
                .collect(Collectors.joining("\n"));
        var policy = new Article("POLICY_BRIEFING", "148977582", "12", "KO", source.get("title").asString(),
                body, source.get("publisher").asString(), null, LocalDate.of(2026, 12, 9),
                source.get("url").asString(), "KOGL_1", source.at("/license/url").asString());
        var run = model(200, sample.get("storyboard").toString(), basePath);
        var doc = generator.generate(run, new ArticleDecision.Correction(policy, 10, "11"), "EDITORIAL", CAST);

        assertRequest(basePath);
        assertEquals(4, doc.storyboard().cuts().size());
        assertEquals(AiException.Reason.LIMIT_EXCEEDED, assertThrows(AiException.class,
                () -> generator.generate(run, candidate(), "EDITORIAL", CAST)).reason());
        assertEquals(1, calls.get());
        var request = sent.get();
        assertEquals("system", request.at("/messages/0/role").asString());
        String system = request.at("/messages/0/content").asString();
        assertTrue(system.contains("SETUP → DEVELOPMENT → TURN → RESOLUTION"));
        assertTrue(system.contains("#/$defs/overlay"));
        assertTrue(system.contains("[사실 확인]") && system.contains("[반환 전 점검]"));
        assertFalse(system.contains("{{request_json}}"));
        assertFalse(system.contains(policy.title()));
        assertEquals("user", request.at("/messages/1/role").asString());
        assertEquals(JSON.valueToTree(doc.request()), JSON.readTree(request.at("/messages/1/content").asString()));
        assertEquals("12", doc.request().article().sourceRevision());
        assertEquals(sample.get("storyboard"), JSON.valueToTree(doc.storyboard()));
        assertEquals(sample.get("imageSpec"), JSON.valueToTree(doc.imageSpec()));
        var turn = doc.storyboard().cuts().get(2);
        assertTrue(doc.evidenceFor(turn).getFirst().text().contains("최대 100만 원"));
        assertTrue(doc.evidenceFor(doc.storyboard().cuts().getLast()).getFirst().text().contains("조기 종료"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/v1", GMS_PATH})
    void linksKoreanNarrationToTheEnglishSourceAndKeepsTheOriginalByline(String basePath) throws IOException {
        var source = read("/contracts/examples/global-voices.json").get("source");
        // 영문은 API 예시의 사건을 재구성한 테스트 입력이다.
        String body = "Rajab began human rights work in Bahrain in the late 1980s. "
                + "In 2002 he co-founded the Bahrain Center for Human Rights. "
                + "The following year he founded an organization to protect migrant workers. "
                + "In 2011 he took a leading role in establishing the Gulf Centre for Human Rights.";
        var global = new Article("GLOBAL_VOICES", "urn:sample:1", null, "EN", source.get("title").asString(),
                body, "Global Voices", source.get("author").asString(), LocalDate.of(2026, 12, 8),
                source.get("url").asString(), "CC_BY", source.at("/license/url").asString());
        var run = model(200, read("/storyboard/global-voices.json").toString(), basePath);
        var doc = generator.generate(run, new ArticleDecision.NewArticle(global), "RETRO_COMIC", List.of("BAMI"));
        assertRequest(basePath);
        assertEquals(4, doc.storyboard().cuts().size());
        var mock = generator.generate(new ArticleDecision.NewArticle(global), "RETRO_COMIC", List.of("BAMI"));
        assertEquals(doc.request(), mock.request());
        assertEquals(1, calls.get());
        assertEquals(global.author(), doc.request().article().author());
        assertEquals(global.sourceUrl(), doc.request().article().url());
        assertEquals("CC_BY", doc.request().article().license().code());
        assertNull(doc.request().article().sourceRevision());
        var second = doc.storyboard().cuts().get(1);
        assertNull(second.overlay().speakerId());
        assertTrue(second.overlay().captionText().contains("2002년"));
        assertEquals("In 2002 he co-founded the Bahrain Center for Human Rights.", doc.evidenceFor(second).getFirst().text());
    }

    @Test
    void noModelCallForSkippedArticlesOrInvalidPresets() throws IOException {
        var run = model(200, "{}");
        var skip = new ArticleDecision.Skipped(ArticleDecision.SkipReason.REPRINT);
        assertEquals(NOT_ELIGIBLE, assertThrows(StoryboardException.class,
                () -> generator.generate(run, skip, "EDITORIAL", CAST)).reason());
        assertEquals(INVALID_REQUEST, assertThrows(StoryboardException.class,
                () -> generator.generate(run, candidate(), "UNKNOWN", CAST)).reason());
        for (var ids : List.of(List.<String>of(), List.of("BAMI", "BAMI"), List.of("MISSING"))) {
            assertEquals(INVALID_REQUEST, assertThrows(StoryboardException.class,
                    () -> generator.generate(run, candidate(), "EDITORIAL", ids)).reason());
        }
        assertNull(sent.get());
    }

    @Test
    void missingKeyAndUnsupportedOptionsAreRejectedBeforeTransmission() throws IOException {
        model(200, "{}");
        var options = new HashMap<>(Map.of("BASE_URL", url(), "MODEL", "mock-news"));
        assertEquals(AiException.Reason.MODEL_NOT_CONFIGURED,
                assertThrows(AiException.class, () -> configured(options)).reason());
        options.put("API_KEY", "sample-only");
        for (var name : List.of("PROVIDER", "OUTPUT_PARAMETER", "ENCODING", "QUALITIES")) {
            options.put(name, "unsupported");
            assertEquals(AiException.Reason.UNSUPPORTED_OPTION,
                    assertThrows(AiException.class, () -> configured(options)).reason());
            options.remove(name);
        }
        assertNull(sent.get());
    }

    @Test
    void checksEntireStoryboardIncludingSchemaWithoutTruncatingSource() throws IOException {
        var run = model(200, "{}");
        assertEquals(INVALID_RESPONSE, assertThrows(StoryboardException.class,
                () -> generator.generate(run, candidate(), "EDITORIAL", CAST)).reason());
        var original = sent.getAndSet(null).get("messages");
        int total = 3;
        for (JsonNode message : original) {
            total += 3 + message.get("role").asString().getBytes(UTF_8).length
                    + message.get("content").asString().getBytes(UTF_8).length;
        }
        var options = new HashMap<>(Map.of("BASE_URL", url(), "MODEL", "mock-news", "API_KEY", "sample-only"));
        options.put("MAX_INPUT_TOKENS", String.valueOf(total - 1));
        assertEquals(INPUT_LIMIT_EXCEEDED, assertThrows(StoryboardException.class,
                () -> generator.generate(configured(options), candidate(), "EDITORIAL", CAST)).reason());
        assertNull(sent.get());
        options.put("MAX_INPUT_TOKENS", String.valueOf(total));
        assertEquals(INVALID_RESPONSE, assertThrows(StoryboardException.class,
                () -> generator.generate(configured(options), candidate(), "EDITORIAL", CAST)).reason());
        assertEquals(original, sent.get().get("messages"));
    }

    @Test
    void defaultsToLocalFourCutsWithoutCredentials() {
        var doc = generator.generate(candidate(), "EDITORIAL", CAST);
        assertEquals(4, doc.storyboard().cuts().size());
        assertEquals("모의 실행용 뉴스툰", doc.storyboard().headline());
        assertEquals("목표는 82.1%입니다.", doc.evidenceFor(doc.storyboard().cuts().getLast()).getFirst().text());
        assertEquals(doc, generator.generate(Run.mock(), candidate(), "EDITORIAL", CAST));
    }

    @ParameterizedTest
    @ValueSource(strings = {"caption", "note", "scene", "world"})
    void rejectsLowQualityGmsOutputBeforeImagesAndOnResume(String defect) throws IOException {
        var sample = generator.generate(candidate(), "EDITORIAL", CAST).storyboard();
        ObjectNode board = (ObjectNode) JSON.valueToTree(sample);
        var second = (ObjectNode) board.at("/cuts/1");
        var overlay = (ObjectNode) second.get("overlay");
        switch (defect) {
            case "caption" -> overlay.put("captionText", " 어떤  소식인지 읽어 볼까요! ");
            case "note" -> overlay.put("note", overlay.get("captionText").asString());
            case "scene" -> second.put("action", board.at("/cuts/0/action").asString());
            case "world" -> ((ObjectNode) board.get("world")).put("setting", "  ");
        }
        String content = board.toString();
        var run = model(200, content, GMS_PATH);
        assertEquals(INVALID_RESPONSE, assertThrows(StoryboardException.class,
                () -> generator.generate(run, candidate(), "EDITORIAL", CAST)).reason());
        assertEquals(INVALID_RESPONSE, assertThrows(StoryboardException.class,
                () -> generator.generate(run, candidate(), "EDITORIAL", CAST, content.getBytes(UTF_8))).reason());
        assertRequest(GMS_PATH);
    }

    @Test
    void malformedModelOutputIsNotSilentlyReplaced() throws IOException {
        var run = model(200, "{\"cuts\":[]}");
        assertEquals(INVALID_RESPONSE, assertThrows(StoryboardException.class,
                () -> generator.generate(run, candidate(), "EDITORIAL", CAST)).reason());
        var evidence = JSON.readTree(sent.get().at("/messages/1/content").asString()).at("/article/evidence");
        assertEquals(2, evidence.size());
        assertEquals("목표는 82.1%입니다.", evidence.get(1).get("text").asString());
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 429, 503})
    void failsOnceWithoutExposingProviderErrors(int status) throws IOException {
        var run = model(status, "example-private-response", GMS_PATH);
        var error = assertThrows(StoryboardException.class,
                () -> generator.generate(run, candidate(), "EDITORIAL", CAST));
        assertRequest(GMS_PATH);
        assertEquals(REQUEST_FAILED, error.reason());
        assertFalse(error.getMessage().contains("example-private-response"));
        assertNull(error.getCause());
    }

    private void assertRequest(String basePath) {
        assertEquals(1, calls.get());
        assertEquals("POST " + basePath + "/chat/completions", requestTarget);
        assertEquals("Bearer sample-only", authorization);
        var request = sent.get();
        assertEquals("json_object", request.at("/response_format/type").asString());
        if (GMS_PATH.equals(basePath)) {
            assertEquals("gpt-4.1-mini", request.get("model").asString());
            assertEquals(2048, request.get("max_tokens").asInt());
            assertFalse(request.has("max_completion_tokens"));
        } else {
            assertEquals("mock-news", request.get("model").asString());
            assertEquals(2048, request.get("max_completion_tokens").asInt());
            assertFalse(request.has("max_tokens"));
        }
    }

    private static ArticleDecision candidate() {
        return new ArticleDecision.NewArticle(new Article("POLICY_BRIEFING", "42", "1", "KO", "새 기사",
                "첫 문장입니다. 목표는 82.1%입니다.", "기관", null, LocalDate.of(2026, 12, 9),
                "https://www.korea.kr/news/policyNewsView.do?newsId=42", "KOGL_1",
                "https://www.kogl.or.kr/info/licenseType1.do"));
    }

    private Run model(int status, String content) throws IOException {
        return model(status, content, "/v1");
    }

    private Run model(int status, String content, String basePath) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(basePath + "/chat/completions", exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                requestTarget = exchange.getRequestMethod() + " " + exchange.getRequestURI();
                authorization = exchange.getRequestHeaders().getFirst("Authorization");
                sent.set(JSON.readTree(exchange.getRequestBody().readAllBytes()));
                String response = """
                        {"id":"test","object":"chat.completion","created":1,"model":"mock-news",
                         "choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant","content":%s}}]}
                        """.formatted(JSON.writeValueAsString(content));
                byte[] payload = (status == 200 ? response : content).getBytes(UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, payload.length);
                exchange.getResponseBody().write(payload);
            }
        });
        server.start();
        if (GMS_PATH.equals(basePath)) {
            return configured(Map.of("API_KEY", "sample-only", "MODEL", "gpt-4.1-mini",
                    "PROVIDER", "OPENAI_COMPATIBLE", "BASE_URL", origin() + basePath,
                    "CONTEXT_WINDOW", "128000", "OUTPUT_PARAMETER", "MAX_TOKENS", "ENCODING", "O200K_BASE"));
        }
        return configured(Map.of("API_KEY", "sample-only", "MODEL", "mock-news", "BASE_URL", url()));
    }

    private String url() {
        return origin() + "/v1";
    }

    private String origin() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static Run configured(Map<String, String> options) {
        return GenerationTestSupport.start(options.get("BASE_URL"), options);
    }

    private static JsonNode read(String path) throws IOException {
        try (var stream = StoryboardGeneratorTest.class.getResourceAsStream(path)) {
            return JSON.readTree(Objects.requireNonNull(stream));
        }
    }
}
