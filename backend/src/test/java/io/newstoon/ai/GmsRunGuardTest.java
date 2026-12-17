package io.newstoon.ai;

import com.sun.net.httpserver.HttpServer;
import io.newstoon.ai.AiUsage.*;
import io.newstoon.ai.GenerationPolicy.Mode;
import io.newstoon.ai.GenerationPolicy.Run;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static io.newstoon.ai.AiException.Reason.*;
import static io.newstoon.ai.GenerationTestSupport.*;
import static io.newstoon.ai.GmsRunGuard.Decision.*;
import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GmsRunGuardTest {
    private static final Call TEXT = Call.storyboard("mock-news");
    private static final String SIZE = "1024x1536";
    private static final ArticleRef OTHER = new ArticleRef("GLOBAL_VOICES", "42", null, null);
    private static final String STORY = """
            {"id":"test","object":"chat.completion","created":1,"model":"mock-news",
             "choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant","content":"ok"}}]}
            """;
    private static final String PANEL = """
            {"data":[{"b64_json":"AQ=="}]}
            """;
    private final AtomicInteger calls = new AtomicInteger();
    private HttpServer server;
    private String url;
    private ConfigurableApplicationContext app;
    private GmsRunGuard guard;
    private Generation generation;
    private Map<String, Object> values;

    @BeforeAll
    void open() throws IOException {
        app = testApplication();
        guard = app.getBean(GmsRunGuard.class);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                var path = exchange.getRequestURI().getPath();
                var body = (path.endsWith("/chat/completions") ? STORY : PANEL).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    @AfterAll
    void close() {
        server.stop(0);
        app.close();
    }

    @BeforeEach
    void reset() {
        generation = Generation.create();
        values = options(url);
        calls.set(0);
    }

    private Run run(Generation id) {
        authenticate("ROLE_ADMIN");
        try {
            return new GenerationPolicy(AiSettingsTest.settings(values), app.getBean(AiUsage.class), url)
                    .start(Mode.GMS, id);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private String send(Run run, ArticleRef article) {
        return run.requestStoryboard(article, List.of(new UserMessage("test")), text -> text);
    }

    private static Call panel(int cut) {
        return new Call(AiSettings.Purpose.IMAGE, "mock-image", cut, SIZE, "low");
    }

    @Test
    void simultaneousRunsWithDifferentAttemptsSendOneStoryboardAndOneFirstCut() throws Exception {
        var first = run(generation);
        var second = run(generation);
        race(() -> send(first, ARTICLE), () -> send(second, ARTICLE));
        assertEquals(1, calls.get());
        assertEquals(ALREADY_SENT, guard.check(generation, ARTICLE, TEXT));

        // 독립적으로 복원한 전송기 두 개가 같은 컷을 요청해도 DB에서 한 번만 허용한다.
        var left = new GmsImages(first, ARTICLE, SIZE, "low");
        var right = new GmsImages(second, ARTICLE, SIZE, "low");
        race(() -> left.generate(1, "test", bytes -> bytes), () -> right.generate(1, "test", bytes -> bytes));
        assertEquals(2, calls.get());
        assertEquals(ALREADY_SENT, guard.check(generation, ARTICLE, panel(1)));
        assertEquals(ALLOWED, guard.check(generation, ARTICLE, panel(2)));
        assertEquals(2, guard.steps(generation).size());
    }

    @Test
    void twoArticlesCompetingForTheSameBatchSendOnlyOneRequest() throws Exception {
        var first = run(new Generation(generation.requestId(), 70L));
        var second = run(new Generation(Generation.create().requestId(), 70L));
        race(() -> send(first, ARTICLE), () -> send(second, OTHER));
        assertEquals(1, calls.get());
        assertEquals(1, guard.steps(first.generation()).size());
    }

    private static void race(Runnable left, Runnable right) throws Exception {
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var results = pool.invokeAll(List.of(contender(barrier, left), contender(barrier, right)));
            assertNotEquals(results.getFirst().get(), results.getLast().get());
        }
    }

    private static Callable<Boolean> contender(CyclicBarrier barrier, Runnable action) {
        return () -> {
            barrier.await(5, TimeUnit.SECONDS);
            try {
                action.run();
                return true;
            } catch (AiException e) {
                assertEquals(LIMIT_EXCEEDED, e.reason());
                return false;
            }
        };
    }

    @Test
    void sameBatchOrSameRequestCannotGetAnotherArticleOrStoryboard() {
        var original = new Generation(generation.requestId(), 71L);
        var retry = new Generation(original.requestId(), 72L);
        var otherRequest = new Generation(Generation.create().requestId(), 71L);
        assertEquals("ok", send(run(original), ARTICLE));
        assertEquals(ARTICLE_MISMATCH, guard.check(original, OTHER, TEXT));
        var newer = new ArticleRef(ARTICLE.sourceProvider(), ARTICLE.sourceArticleKey(), "2", null);
        assertEquals(ARTICLE_MISMATCH, guard.check(original, newer, panel(1)));
        assertEquals(EXECUTION_CONFLICT, guard.check(otherRequest, OTHER, TEXT));
        assertEquals(ALREADY_SENT, guard.check(retry, ARTICLE, TEXT));
        assertEquals(LIMIT_EXCEEDED, assertThrows(AiException.class, () -> send(run(original), OTHER)).reason());
        assertEquals(LIMIT_EXCEEDED, assertThrows(AiException.class, () -> send(run(otherRequest), OTHER)).reason());
        assertEquals(LIMIT_EXCEEDED, assertThrows(AiException.class, () -> send(run(retry), ARTICLE)).reason());
        assertEquals(1, calls.get());
        assertEquals(1, guard.steps(original).size());
    }

    @Test
    void onlyFourOrderedImagesAndNoResendOfACompletedCut() {
        var run = run(generation);
        assertEquals(OUT_OF_ORDER, guard.check(generation, ARTICLE, panel(1)));
        var images = run.claimImages(send(run, ARTICLE), SIZE, "low");
        assertEquals(OUT_OF_ORDER, guard.check(generation, ARTICLE, panel(2)));
        for (int i = 1; i <= 4; i++) {
            assertArrayEquals(new byte[]{1}, images.generate(i, "test", bytes -> bytes));
        }
        assertEquals(LIMIT_EXCEEDED, assertThrows(AiException.class,
                () -> images.generate(5, "test", bytes -> bytes)).reason());
        var restored = new GmsImages(run(generation), ARTICLE, SIZE, "low");
        assertEquals(LIMIT_EXCEEDED, assertThrows(AiException.class,
                () -> restored.generate(1, "test", bytes -> bytes)).reason());
        assertEquals(5, calls.get());
        assertEquals(5, guard.steps(generation).size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "", "5"})
    void rechecksServerLimitsBeforeDispatch(String limit) {
        var run = run(generation);
        values.put("NEWSTOON_GMS_MAX_IMAGES", limit);
        assertEquals(INVALID_RUN_LIMIT, assertThrows(AiException.class, () -> send(run, ARTICLE)).reason());
        assertEquals(0, calls.get());
        assertTrue(guard.steps(generation).isEmpty());
    }

    @Test
    void revokingApprovalStopsTheNextImage() {
        var run = run(generation);
        var images = run.claimImages(send(run, ARTICLE), SIZE, "low");
        values.put("NEWSTOON_GMS_ENABLED", "false");
        assertEquals(GMS_DISABLED, assertThrows(AiException.class,
                () -> images.generate(1, "test", bytes -> bytes)).reason());
        assertEquals(1, calls.get());
        assertEquals(1, guard.steps(generation).size());
    }

    @Test
    void aCreditCapRequiresMoreThanTokenPricesOrAnImageCount() {
        values.put("NEWSTOON_GMS_CREDIT_CAP", "100");
        assertEquals(CREDIT_UNVERIFIED, assertThrows(AiException.class, () -> run(generation)).reason());
        values.put("NEWSTOON_STORYBOARD_MODEL", "gpt-4.1-mini");
        values.put("NEWSTOON_IMAGE_MODEL", "gpt-image-2");
        assertEquals(CREDIT_UNVERIFIED, assertThrows(AiException.class, () -> run(generation)).reason());
        assertEquals(0, calls.get());
        assertTrue(guard.steps(generation).isEmpty());
    }
}
