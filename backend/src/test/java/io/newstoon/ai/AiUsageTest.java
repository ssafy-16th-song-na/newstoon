package io.newstoon.ai;

import com.sun.net.httpserver.HttpServer;
import io.newstoon.ai.AiUsage.*;
import io.newstoon.collection.ArticleDecision;
import io.newstoon.persistence.Article;
import io.newstoon.persistence.ArticleMapper;
import io.newstoon.storyboard.StoryboardException;
import io.newstoon.storyboard.StoryboardGenerator;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AiUsageTest {
    private static final String MODEL = "gpt-4.1-mini";
    private static final List<String> CAST = List.of("MINJI", "MARKET_GUIDE");
    private static final String TOKENS = """
            {"prompt_tokens":17,"completion_tokens":9,"total_tokens":26}
            """;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private ConfigurableApplicationContext app;
    private AiUsage recorder;
    private AiUsageMapper mapper;
    private JdbcTemplate db;
    private StoryboardGenerator generator;
    private Article article;
    private String content;
    private final AtomicInteger calls = new AtomicInteger();
    private HttpServer server;
    private CountDownLatch release;

    @BeforeAll
    void setUp() throws IOException {
        app = GenerationTestSupport.testApplication();
        recorder = app.getBean(AiUsage.class);
        mapper = app.getBean(AiUsageMapper.class);
        db = app.getBean(JdbcTemplate.class);
        generator = app.getBean(StoryboardGenerator.class);
        try (var in = getClass().getResourceAsStream("/comic-generation/examples/onnuri.json")) {
            var sample = JSON.readTree(Objects.requireNonNull(in));
            content = sample.get("storyboard").toString();
            var source = sample.at("/request/article");
            var body = source.get("evidence").valueStream().map(e -> e.get("text").asString())
                    .collect(Collectors.joining("\n"));
            article = new Article("POLICY_BRIEFING", "148977582", "12", "KO", source.get("title").asString(),
                    body, source.get("publisher").asString(), null, LocalDate.of(2026, 12, 9),
                    source.get("url").asString(), "KOGL_1", source.at("/license/url").asString());
        }
    }

    @AfterAll
    void close() {
        app.close();
    }

    @BeforeEach
    void reset() {
        calls.set(0);
        release = new CountDownLatch(1);
        db.update("DELETE FROM ai_usage");
    }

    @AfterEach
    void stopServer() {
        release.countDown();
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    @Test
    void mockAndRejectedInputLeaveNoAttempts() throws IOException {
        var run = loopback(content, TOKENS, false);
        generator.generate(new ArticleDecision.NewArticle(article), "EDITORIAL", CAST);
        var error = assertThrows(AiException.class,
                () -> run.requestStoryboard(GenerationTestSupport.ARTICLE, List.of(), text -> text));
        assertEquals(AiException.Reason.UNSUPPORTED_OPTION, error.reason());
        assertEquals(0, calls.get());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM ai_usage", Integer.class));
    }

    @Test
    void successfulCallSurvivesArticleRollbackAndCanBeLinkedAfterPublication() throws IOException {
        var run = loopback(content, TOKENS, false);
        var articles = app.getBean(ArticleMapper.class);
        new TransactionTemplate(app.getBean(PlatformTransactionManager.class)).executeWithoutResult(tx -> {
            generator.generate(run, new ArticleDecision.NewArticle(article), "EDITORIAL", CAST);
            articles.insert(article);
            var id = articles.findIdBySource(article.sourceProvider(), article.sourceArticleKey()).orElseThrow();
            assertEquals(1, mapper.linkArticle(run.generation().requestId(), id));
            tx.setRollbackOnly();
        });
        assertTrue(articles.findIdBySource(article.sourceProvider(), article.sourceArticleKey()).isEmpty());
        var row = onlyRow();
        assertEquals(1, calls.get());
        assertEquals("SUCCESS", row.get("outcome"));
        assertNull(row.get("article_id"));
        assertEquals("148977582", row.get("source_article_key"));
        assertEquals("12", row.get("source_revision"));
        assertEquals(27L, row.get("batch_execution_id"));
        assertEquals(MODEL, row.get("requested_model"));
        assertEquals(MODEL, row.get("response_model"));
        assertEquals(17, row.get("input_tokens"));
        assertEquals(9, row.get("output_tokens"));
        assertEquals(26, row.get("total_tokens"));
        assertEquals("GMS-2026-12-15", row.get("price_version"));
        assertEquals("ESTIMATED", row.get("cost_status"));
        assertAmount("0.212", (BigDecimal) row.get("estimated_cost"));
        assertFalse(row.toString().contains("sample-only"));
        assertFalse(row.toString().contains(article.title()));
        assertNotNull(row.get("started_at"));
        assertNotNull(row.get("finished_at"));

        articles.insert(article);
        long id = articles.findIdBySource(article.sourceProvider(), article.sourceArticleKey()).orElseThrow();
        assertEquals(1, mapper.linkArticle(run.generation().requestId(), id));
        assertEquals(id, onlyRow().get("article_id"));
    }

    @Test
    void invalidStoryboardStillRecordsUsageAndCorrectionId() throws IOException {
        var run = loopback("{broken", TOKENS, false);
        var error = assertThrows(StoryboardException.class, () -> generator.generate(run,
                new ArticleDecision.Correction(article, 73L, "11"), "EDITORIAL", CAST));
        assertEquals(StoryboardException.Reason.INVALID_RESPONSE, error.reason());
        var row = onlyRow();
        assertEquals("INVALID_RESPONSE", row.get("outcome"));
        assertEquals(73L, row.get("article_id"));
        assertAmount("0.212", (BigDecimal) row.get("estimated_cost"));
        assertEquals(1, calls.get());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void distinguishesMissingUsageFromExplicitZero(boolean missing) throws IOException {
        var run = loopback(content, missing ? null : """
                {"prompt_tokens":0,"completion_tokens":0,"total_tokens":0}
                """, false);
        generator.generate(run, new ArticleDecision.NewArticle(article), "EDITORIAL", CAST);
        var row = onlyRow();
        assertEquals(missing ? "UNKNOWN" : "ESTIMATED", row.get("cost_status"));
        if (missing) {
            assertNull(row.get("input_tokens"));
            assertNull(row.get("estimated_cost"));
        } else {
            assertEquals(0, row.get("input_tokens"));
            assertAmount("0", (BigDecimal) row.get("estimated_cost"));
        }
        assertEquals(1, calls.get());
    }

    @Test
    void timeoutHasOneAttemptAndUnknownCost() throws IOException {
        var run = loopback(content, TOKENS, true);
        var error = assertThrows(StoryboardException.class, () -> generator.generate(run,
                new ArticleDecision.NewArticle(article), "EDITORIAL", CAST));
        assertEquals(StoryboardException.Reason.REQUEST_FAILED, error.reason());
        release.countDown();
        var restored = openRun(run.generation(), false);
        var blocked = assertThrows(AiException.class, () -> generator.generate(restored,
                new ArticleDecision.NewArticle(article), "EDITORIAL", CAST));
        assertEquals(AiException.Reason.LIMIT_EXCEEDED, blocked.reason());
        var ref = new ArticleRef(article.sourceProvider(), article.sourceArticleKey(), article.sourceRevision(), null);
        assertEquals(GmsRunGuard.Decision.REVIEW_REQUIRED, app.getBean(GmsRunGuard.class)
                .check(run.generation(), ref, Call.storyboard(MODEL)));
        var row = onlyRow();
        assertEquals(1, calls.get());
        assertEquals("REQUEST_FAILED", row.get("outcome"));
        assertEquals("UNKNOWN", row.get("cost_status"));
        assertNull(row.get("estimated_cost"));
    }

    private GenerationPolicy.Run loopback(String text, String usage, boolean delay) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var response = JSON.createObjectNode().put("id", "test").put("model", MODEL)
                .put("object", "chat.completion").put("created", 1);
        response.putArray("choices").addObject().put("index", 0).put("finish_reason", "stop")
                .putObject("message").put("role", "assistant").put("content", text);
        if (usage != null) {
            response.set("usage", JSON.readTree(usage));
        }
        var payload = JSON.writeValueAsBytes(response);
        server.createContext("/v1/chat/completions", exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                if (delay) {
                    release.await(8, TimeUnit.SECONDS);
                    return;
                }
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, payload.length);
                exchange.getResponseBody().write(payload);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        server.start();
        return openRun(new Generation(Generation.create().requestId(), 27L), delay);
    }

    private GenerationPolicy.Run openRun(Generation generation, boolean delay) {
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
        return GenerationTestSupport.start(url, Map.of("MODEL", MODEL, "BASE_URL", url,
                "API_KEY", "sample-only", "TIMEOUT_SECONDS", delay ? "1" : "10"),
                recorder, generation);
    }

    private Map<String, Object> onlyRow() {
        return db.queryForMap("SELECT * FROM ai_usage");
    }

    private static void assertAmount(String expected, BigDecimal amount) {
        assertEquals(0, new BigDecimal(expected).compareTo(amount));
    }
}
