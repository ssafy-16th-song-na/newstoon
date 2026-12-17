package io.newstoon.ai;

import com.sun.net.httpserver.HttpServer;
import io.newstoon.collection.ArticleDecision;
import io.newstoon.image.PanelException;
import io.newstoon.image.PanelImages;
import io.newstoon.image.PanelStore;
import io.newstoon.persistence.Article;
import io.newstoon.storyboard.PanelPrompts;
import io.newstoon.storyboard.StoryboardDocument;
import io.newstoon.storyboard.StoryboardGenerator;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PanelGenerationTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String PREFIX = "/gmsapi/api.openai.com/v1";
    private static final String SIZE = "1024x1536";
    private static final String QUALITY = "low";
    private static final List<String> CAST = List.of("MINJI", "MARKET_GUIDE");

    private record Sent(String method, String path, String auth, JsonNode body) { }

    private final List<Sent> requests = new CopyOnWriteArrayList<>();
    private ConfigurableApplicationContext app;
    private JdbcTemplate db;
    private ArticleDecision decision;
    private String chat;
    private String success;
    private HttpServer server;
    private GenerationPolicy.Run run;
    private PanelImages service;
    private StoryboardDocument document;
    @TempDir Path root;

    @BeforeAll
    void setUp() throws IOException {
        app = GenerationTestSupport.testApplication();
        db = app.getBean(JdbcTemplate.class);
        try (var in = getClass().getResourceAsStream("/comic-generation/examples/onnuri.json")) {
            var sample = JSON.readTree(Objects.requireNonNull(in));
            var source = sample.at("/request/article");
            var body = source.get("evidence").valueStream().map(e -> e.get("text").asString())
                    .collect(Collectors.joining("\n"));
            var article = new Article("POLICY_BRIEFING", "148977582", "12", "KO", source.get("title").asString(),
                    body, source.get("publisher").asString(), null, LocalDate.of(2026, 12, 9),
                    source.get("url").asString(), "KOGL_1", source.at("/license/url").asString());
            decision = new ArticleDecision.Correction(article, 73L, "11");
            chat = """
                    {"id":"test","object":"chat.completion","created":1,"model":"gpt-4.1-mini",
                    "choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant","content":%s}}]}
                    """.formatted(JSON.writeValueAsString(sample.get("storyboard").toString()));
        }
        var png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(512, 768, BufferedImage.TYPE_INT_RGB), "png", png);
        success = response(Base64.getEncoder().encodeToString(png.toByteArray()));
    }

    private String response(String image) {
        return """
                {"model":"gpt-image-2","data":[{"b64_json":"%s"}],
                "usage":{"input_tokens":3,"output_tokens":5,"total_tokens":8}}
                """.formatted(image);
    }

    @BeforeEach
    void reset() {
        db.update("DELETE FROM ai_usage");
        requests.clear();
        service = new PanelImages(app.getBean(PanelPrompts.class), new PanelStore(root.toString()));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @AfterAll
    void close() {
        app.close();
    }

    private void start(int thirdStatus, String thirdBody) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                var path = exchange.getRequestURI().getPath();
                var body = exchange.getRequestBody().readAllBytes();
                int status = 200;
                String reply = chat;
                if (!path.equals(PREFIX + "/chat/completions")) {
                    requests.add(new Sent(exchange.getRequestMethod(), path,
                            exchange.getRequestHeaders().getFirst("Authorization"), JSON.readTree(body)));
                    status = requests.size() == 3 ? thirdStatus : 200;
                    reply = requests.size() == 3 ? thirdBody : success;
                }
                var data = reply.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, data.length);
                exchange.getResponseBody().write(data);
            }
        });
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + PREFIX;
        var settings = GenerationTestSupport.options(url);
        settings.put("NEWSTOON_STORYBOARD_MODEL", "gpt-4.1-mini");
        settings.put("NEWSTOON_IMAGE_MODEL", "gpt-image-2");
        GenerationTestSupport.authenticate("ROLE_ADMIN");
        try {
            run = new GenerationPolicy(AiSettingsTest.settings(settings), app.getBean(AiUsage.class), url)
                    .start(GenerationPolicy.Mode.GMS);
        } finally {
            SecurityContextHolder.clearContext();
        }
        document = app.getBean(StoryboardGenerator.class).generate(run, decision, "EDITORIAL", CAST);
    }

    @Test
    void sendsFourScenesWithoutOverlayAndJournalsEachImageOnce() throws IOException {
        start(200, success);
        var stored = service.generate(run, document, SIZE, QUALITY);
        assertEquals(4, stored.imageUrls().size());
        var duplicate = assertThrows(AiException.class, () -> service.generate(run, document, SIZE, QUALITY));
        assertEquals(AiException.Reason.LIMIT_EXCEEDED, duplicate.reason());
        assertEquals(4, requests.size());
        var rows = db.queryForList("SELECT * FROM ai_usage WHERE purpose = 'IMAGE' ORDER BY cut_no");
        assertEquals(4, rows.size());
        for (int i = 0; i < 4; i++) {
            var sent = requests.get(i);
            assertEquals("POST", sent.method());
            assertEquals(PREFIX + "/images/generations", sent.path());
            assertEquals("Bearer sample-image", sent.auth());
            var input = sent.body();
            assertEquals("gpt-image-2", input.path("model").asString());
            assertEquals(SIZE, input.path("size").asString());
            assertEquals(QUALITY, input.path("quality").asString());
            assertEquals(1, input.path("n").asInt());
            var prompt = input.path("prompt").asString();
            var cut = document.storyboard().cuts().get(i);
            assertTrue(prompt.contains((i + 1) + " / " + cut.beat()));
            assertTrue(prompt.contains(cut.action()));
            assertTrue(prompt.contains(document.storyboard().world().setting()));
            for (var c : document.request().characters()) {
                assertEquals(cut.castIds().contains(c.characterId()), prompt.contains(c.appearance()));
            }
            assertTrue(prompt.contains("상단 25%") && prompt.contains("하단 15%"));
            assertFalse(prompt.contains("{{") || prompt.contains("참고문헌"));
            assertFalse(prompt.contains(cut.overlay().captionText()));
            assertFalse(prompt.contains(document.request().article().url()));

            String path = "images/toons/" + stored.generationId() + "/0" + (i + 1) + ".jpg";
            assertEquals("/" + path, stored.imageUrls().get(i));
            var jpeg = ImageIO.read(root.resolve(path).toFile());
            assertEquals(1080, jpeg.getWidth());
            assertEquals(1920, jpeg.getHeight());
            var row = rows.get(i);
            assertEquals(i + 1, ((Number) row.get("cut_no")).intValue());
            assertEquals(run.generation().requestId(), row.get("generation_request_id"));
            assertEquals(73L, row.get("article_id"));
            assertEquals("12", row.get("source_revision"));
            assertEquals("SUCCESS", row.get("outcome"));
            assertEquals(1, row.get("image_count"));
            assertEquals(3, row.get("input_tokens"));
            assertEquals(5, row.get("output_tokens"));
            assertEquals(0, new BigDecimal("1.74").compareTo((BigDecimal) row.get("estimated_cost")));
        }
    }

    @ParameterizedTest
    @CsvSource({"503,http,REQUEST_FAILED", "200,broken,INVALID_IMAGE", "200,url,INVALID_RESPONSE",
            "200,json,INVALID_RESPONSE", "200,base64,INVALID_RESPONSE", "200,extra,INVALID_RESPONSE"})
    void thirdFailureStopsCallsKeepsUsageAndDiscardsFiles(int status, String kind, PanelException.Reason reason)
            throws IOException {
        start(status, switch (kind) {
            case "broken" -> response("AQID");
            case "base64" -> response("%%");
            case "url" -> "{\"data\":[{\"url\":\"https://example.invalid/image\"}]}";
            case "extra" -> "{\"data\":[{},{}]}";
            default -> "{";
        });
        var error = assertThrows(PanelException.class, () -> service.generate(run, document, SIZE, QUALITY));
        assertEquals(reason, error.reason());
        assertEquals(3, error.cutNo());
        assertThrows(AiException.class, () -> service.generate(run, document, SIZE, QUALITY));
        assertEquals(3, requests.size());
        var rows = db.queryForList("SELECT * FROM ai_usage WHERE purpose = 'IMAGE' ORDER BY cut_no");
        assertEquals(3, rows.size());
        assertEquals("SUCCESS", rows.getFirst().get("outcome"));
        var third = rows.getLast();
        assertEquals(3, ((Number) third.get("cut_no")).intValue());
        assertEquals(status == 200 ? "INVALID_RESPONSE" : "REQUEST_FAILED", third.get("outcome"));
        if (kind.equals("broken")) {
            assertEquals(8, third.get("total_tokens"));
            assertEquals("ESTIMATED", third.get("cost_status"));
        } else if (status == 503) {
            assertEquals("UNKNOWN", third.get("cost_status"));
        }
        var guard = app.getBean(GmsRunGuard.class);
        var article = new AiUsage.ArticleRef("POLICY_BRIEFING", "148977582", "12", 73L);
        var failed = new AiUsage.Call(AiSettings.Purpose.IMAGE, "gpt-image-2", 3, SIZE, QUALITY);
        assertEquals(status == 200 ? GmsRunGuard.Decision.INVALID_RESPONSE : GmsRunGuard.Decision.REVIEW_REQUIRED,
                guard.check(run.generation(), article, failed));
        var repeat = AiUsage.Attempt.create(run.generation(), article, failed);
        assertFalse(app.getBean(AiUsage.class)
                .begin(repeat, GenerationPolicy.Mode.GMS, GenerationPolicy.Source.GMS, false));
        assertEquals(4, guard.steps(run.generation()).size());
        assertFalse(Files.exists(root.resolve("mock")));
        try (var stage = Files.list(root.resolve(".staging"));
             var finalDir = Files.list(root.resolve("images/toons"))) {
            assertEquals(0, stage.count());
            assertEquals(0, finalDir.count());
        }
    }

    @Test
    void rejectsOtherRunsAndDisallowedOptionsBeforeSendingAnyImage() throws IOException {
        start(200, success);
        var mock = app.getBean(StoryboardGenerator.class).generate(decision, "EDITORIAL", CAST);
        assertEquals(AiException.Reason.MODE_MISMATCH, assertThrows(AiException.class,
                () -> service.generate(run, mock, SIZE, QUALITY)).reason());
        assertEquals(AiException.Reason.UNSUPPORTED_OPTION, assertThrows(AiException.class,
                () -> service.generate(run, document, "1080x1920", QUALITY)).reason());
        assertEquals(AiException.Reason.UNSUPPORTED_OPTION, assertThrows(AiException.class,
                () -> service.generate(run, document, SIZE, "high")).reason());
        assertTrue(requests.isEmpty());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM ai_usage WHERE purpose = 'IMAGE'", Integer.class));
    }
}
