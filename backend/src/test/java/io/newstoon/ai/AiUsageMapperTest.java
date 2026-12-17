package io.newstoon.ai;

import io.newstoon.ai.AiUsage.*;
import io.newstoon.ai.GenerationPolicy.Mode;
import io.newstoon.ai.GenerationPolicy.Source;
import org.junit.jupiter.api.*;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static io.newstoon.ai.AiSettings.Purpose.*;
import static io.newstoon.ai.AiUsage.Outcome.*;
import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AiUsageMapperTest {
    private static final ArticleRef ARTICLE = new ArticleRef("GLOBAL_VOICES", "example-42", null, null);
    private static final Call TEXT = Call.storyboard("gpt-4.1-mini");
    private static final Reading TEXT_USAGE = new Reading("gpt-4.1-mini", 17, 9, 26, null);
    private ConfigurableApplicationContext app;
    private AiUsage usage;
    private AiUsageMapper mapper;
    private JdbcTemplate db;

    @BeforeAll
    void open() {
        app = GenerationTestSupport.testApplication();
        usage = app.getBean(AiUsage.class);
        mapper = app.getBean(AiUsageMapper.class);
        db = app.getBean(JdbcTemplate.class);
    }

    @BeforeEach
    void reset() {
        db.update("DELETE FROM ai_usage");
    }

    @AfterAll
    void close() {
        app.close();
    }

    @Test
    void oneStoryboardFourCutsAndOneRetryHaveSixAttemptsAcrossTwoExecutions() {
        var first = new Generation(Generation.create().requestId(), 101L);
        var retry = new Generation(first.requestId(), 102L);
        record(usage, Attempt.create(first, ARTICLE, TEXT), SUCCESS, TEXT_USAGE);
        var tokens = new Reading("gpt-image-2", 3, 5, 8, 1);
        for (int cut = 1; cut <= 4; cut++) {
            var image = new Call(IMAGE, "gpt-image-2", cut, "1024x1024", "low");
            var attempt = Attempt.create(first, ARTICLE, image);
            record(usage, attempt, cut == 4 ? INVALID_RESPONSE : SUCCESS, tokens);
            assertFalse(usage.begin(attempt, Mode.GMS, Source.GMS, false));
            usage.finish(attempt, SUCCESS, Reading.unknown());
            if (cut == 4) {
                var repeat = Attempt.create(retry, ARTICLE, image);
                assertEquals(attempt.operationId(), repeat.operationId());
                assertNotEquals(attempt.attemptId(), repeat.attemptId());
                assertFalse(usage.begin(repeat, Mode.GMS, Source.GMS, false));
                historical(repeat, SUCCESS, tokens, app.getBean(AiPricing.class));
            }
        }

        var before = mapper.summarize(ARTICLE.sourceProvider(), ARTICLE.sourceArticleKey());
        var skipped = Attempt.create(first, ARTICLE, TEXT);
        assertFalse(usage.begin(skipped, Mode.MOCK, null, false));
        assertFalse(usage.begin(skipped, Mode.LOCAL, Source.LOCAL, false));
        assertFalse(usage.begin(skipped, Mode.GMS, Source.PREGENERATED, false));
        assertFalse(usage.begin(skipped, Mode.GMS, Source.GMS, true));
        assertEquals(before, mapper.summarize(ARTICLE.sourceProvider(), ARTICLE.sourceArticleKey()));
        assertEquals(2, before.size());
        var images = before.stream().filter(row -> row.purpose() == IMAGE).findFirst().orElseThrow();
        assertEquals(5, images.attempts());
        assertEquals(0, images.unknownCount());
        assertAmount("8.70", images.knownCost());
        assertEquals(1, db.queryForObject("""
                SELECT COUNT(*) FROM ai_usage WHERE cut_no = 4 AND outcome = 'INVALID_RESPONSE'
                  AND image_count = 1 AND image_quality = 'low' AND image_size = '1024x1024'
                """, Integer.class));

        var runs = mapper.summarizeGeneration(first.requestId());
        assertEquals(2, runs.size());
        assertEquals(101L, runs.getFirst().batchExecutionId());
        assertEquals(5, runs.getFirst().attempts());
        assertAmount("7.172", runs.getFirst().knownCost());
        assertEquals(102L, runs.getLast().batchExecutionId());
        assertEquals(1, runs.getLast().attempts());
        assertAmount("1.74", runs.getLast().knownCost());
    }

    @Test
    void costsStayAtOriginalPriceAndAreGroupedByCurrency() {
        var generation = Generation.create();
        var old = Attempt.create(generation, ARTICLE, TEXT);
        assertTrue(usage.begin(old, Mode.GMS, Source.GMS, false));
        var changed = priced("test-v2", "CREDIT", "1.00");
        var recorder = new AiUsageRecorder(mapper, changed, app.getBean(GmsRunGuard.class));
        recorder.finish(old, SUCCESS, TEXT_USAGE);
        recorder.finish(old, INVALID_RESPONSE, Reading.unknown());
        historical(Attempt.create(generation, ARTICLE, TEXT), SUCCESS, TEXT_USAGE, changed);
        historical(Attempt.create(generation, ARTICLE, TEXT), SUCCESS, TEXT_USAGE, priced("test-usd", "USD", "0.10"));
        var rows = mapper.summarize(ARTICLE.sourceProvider(), ARTICLE.sourceArticleKey());
        assertEquals(2, rows.size());
        assertEquals("CREDIT", rows.getFirst().currency());
        assertAmount("26.212", rows.getFirst().knownCost());
        assertEquals("USD", rows.getLast().currency());
        assertAmount("2.6", rows.getLast().knownCost());
        assertEquals("GMS-2026-12-15", db.queryForObject(
                "SELECT price_version FROM ai_usage WHERE attempt_id = ?", String.class, old.attemptId()));
        assertEquals(2, mapper.summarizeGeneration(generation.requestId()).size());
    }

    @Test
    void partialTotalsExposeUnknownAndUnfinishedAttempts() {
        var generation = Generation.create();
        record(usage, Attempt.create(generation, ARTICLE, TEXT), REQUEST_FAILED, Reading.unknown());
        var pending = Attempt.create(generation, ARTICLE, TEXT);
        assertFalse(usage.begin(pending, Mode.GMS, Source.GMS, false));
        var pricing = app.getBean(AiPricing.class);
        assertEquals(1, mapper.insert(pending, pending.operationId(), pricing.rate(TEXT)));
        var missing = mapper.summarizeGeneration(generation.requestId()).getFirst();
        assertNull(missing.knownCost());
        assertEquals(2, missing.unknownCount());
        historical(Attempt.create(generation, ARTICLE, TEXT), SUCCESS, TEXT_USAGE, pricing);
        var partial = mapper.summarizeGeneration(generation.requestId()).getFirst();
        assertAmount("0.212", partial.knownCost());
        assertEquals(2, partial.unknownCount());
        assertEquals(3, partial.attempts());
    }

    @Test
    void absentPriceKeepsTokensWithoutInventingACurrencyOrAmount() {
        var generation = Generation.create();
        var attempt = Attempt.create(generation, ARTICLE, Call.storyboard("unpriced"));
        record(usage, attempt, SUCCESS, new Reading("unpriced", 17, 9, 26, null));
        var row = mapper.summarizeGeneration(generation.requestId()).getFirst();
        assertNull(row.currency());
        assertNull(row.knownCost());
        assertEquals(1, row.unknownCount());
        assertEquals(26, db.queryForObject("SELECT total_tokens FROM ai_usage", Integer.class));
    }

    @Test
    void unexpectedResponseModelKeepsMetadataButDoesNotApplyRequestedPrice() {
        var generation = Generation.create();
        record(usage, Attempt.create(generation, ARTICLE, TEXT), SUCCESS,
                new Reading("different-model", 17, 9, 26, null));
        var row = mapper.summarizeGeneration(generation.requestId()).getFirst();
        assertNull(row.knownCost());
        assertEquals(1, row.unknownCount());
        assertEquals("different-model", db.queryForObject("SELECT response_model FROM ai_usage", String.class));
    }

    @Test
    void concurrentReplayInsertsOnlyOneAttempt() throws Exception {
        var attempt = Attempt.create(Generation.create(), ARTICLE, TEXT);
        var barrier = new CyclicBarrier(2);
        Callable<Boolean> insert = () -> {
            barrier.await(5, TimeUnit.SECONDS);
            return usage.begin(attempt, Mode.GMS, Source.GMS, false);
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var results = pool.invokeAll(List.of(insert, insert));
            assertNotEquals(results.getFirst().get(), results.getLast().get());
        }
        usage.finish(attempt, SUCCESS, TEXT_USAGE);
        assertEquals(1, mapper.summarizeGeneration(attempt.generation().requestId()).getFirst().attempts());
    }

    // 기존 원장에 이미 존재할 수 있는 재시도는 새 외부 전송을 허가하지 않고 복원한다.
    private void historical(Attempt attempt, Outcome outcome, Reading reading, AiPricing pricing) {
        assertEquals(1, mapper.insert(attempt, attempt.operationId(), pricing.rate(attempt.call())));
        usage.finish(attempt, outcome, reading);
    }

    private AiPricing priced(String version, String currency, String price) {
        var rate = new BigDecimal(price);
        return new AiPricing(Map.of(STORYBOARD, Map.of(TEXT.requestedModel(),
                new AiPricing.Rate(version, currency, AiPricing.Unit.TOKEN, rate, rate))));
    }

    private static void record(AiUsage recorder, Attempt attempt, Outcome outcome, Reading reading) {
        assertTrue(recorder.begin(attempt, Mode.GMS, Source.GMS, false));
        recorder.finish(attempt, outcome, reading);
    }

    private static void assertAmount(String expected, BigDecimal amount) {
        assertEquals(0, new BigDecimal(expected).compareTo(amount));
    }
}
