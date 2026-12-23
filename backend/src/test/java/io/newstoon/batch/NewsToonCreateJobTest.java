package io.newstoon.batch;

import com.sun.net.httpserver.HttpServer;
import io.newstoon.ai.AiUsage;
import io.newstoon.ai.GenerationPolicy.Mode;
import io.newstoon.ai.GenerationTestSupport;
import io.newstoon.ai.GmsRunGuard;
import io.newstoon.batch.NewsToonCreateJob.Provider;
import io.newstoon.collection.BatchTestSources;
import io.newstoon.collection.globalvoices.GlobalVoicesFeedClient;
import io.newstoon.collection.policy.PolicyBriefingClient;
import io.newstoon.image.PanelImages;
import io.newstoon.image.PanelStore;
import io.newstoon.persistence.*;
import io.newstoon.storyboard.ComicDuo;
import io.newstoon.storyboard.StoryboardGenerator;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static io.newstoon.batch.NewsToonCreateJob.Provider.*;
import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class NewsToonCreateJobTest {
    private static final LocalDate DATE = LocalDate.of(2026, 12, 9);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final Map<String, Object> settings = new ConcurrentHashMap<>();
    private final AtomicInteger scripts = new AtomicInteger();
    private final AtomicInteger images = new AtomicInteger();
    private final List<String> prompts = new CopyOnWriteArrayList<>();
    private final List<String> edits = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private ConfigurableApplicationContext app;
    private NewsToonCreateJob job;
    private JdbcTemplate db;
    @TempDir static Path uploads;
    private JsonNode sample;
    private Article global;
    private List<Article> policyFeed;
    private List<Article> globalFeed;
    private int reads;
    private int pages;
    private volatile int failCut;
    private volatile CountDownLatch waitForResponse;
    private volatile CountDownLatch thirdCut;
    private BatchLaunchService launches;
    private volatile BatchExecutionView duringThirdCut;
    private volatile String script;
    private volatile boolean stale;
    private volatile boolean revoke;

    @BeforeAll
    void open() throws Exception {
        app = GenerationTestSupport.testApplication("--NEWSTOON_UPLOAD_ROOT=" + uploads,
                "--NEWSTOON_DOODLE_REFERENCE=" + uploads.resolve("reference.png"),
                "--logging.level.org.springframework.batch.core.step.AbstractStep=OFF");
        db = app.getBean(JdbcTemplate.class);
        assertEquals(0, count("BATCH_JOB_EXECUTION"));
        sample = json("/comic-generation/examples/onnuri.json");
        var source = json("/contracts/examples/global-voices.json").get("source");
        global = new Article("GLOBAL_VOICES", "urn:sample:1", null, "EN", source.get("title").asString(),
                "Rajab began human rights work in Bahrain in the late 1980s. "
                        + "In 2002 he co-founded the Bahrain Center for Human Rights. "
                        + "The following year he founded an organization to protect migrant workers. "
                        + "In 2011 he took a leading role in establishing the Gulf Centre for Human Rights.",
                "Global Voices", source.get("author").asString(), DATE.minusDays(1), source.get("url").asString(),
                null, null);
        startServer();
        job = createJob("low");
        launches = new BatchLaunchService(job, app.getBean(JobRepository.class),
                app.getBean(BatchExecutionMapper.class), app.getBean(GmsRunGuard.class),
                app.getBean(DailyViewStatisticsJob.class));
    }

    private NewsToonCreateJob createJob(String quality) {
        return createJob(quality, ComicDuo.TORI_CLAY);
    }

    private NewsToonCreateJob createJob(String quality, ComicDuo artwork) {
        var policy = new PolicyBriefingClient("") {
            @Override public List<Article> fetch(LocalDate date) {
                assertEquals(DATE, date);
                reads++;
                return policyFeed;
            }
        };
        var voices = new GlobalVoicesFeedClient() {
            @Override public List<Article> fetch() {
                reads++;
                return globalFeed;
            }
        };
        var rights = BatchTestSources.offline(app.getBean(ArticleMapper.class), url -> {
            pages++;
            assertEquals(global.sourceUrl(), url);
            return """
                    <head><link rel="canonical" href="%s"><meta property="og:title" content="%s"></head>
                    <div class="full-article"><div class="entry-container"><div class="entry">%s</div></div></div>
                    <div class="postfooter-credits">
                      <div class="contributor-name"><span class="credit-label">Written by</span>
                        <a class="user-link">%s</a></div>
                      <div class="license"><a rel="license" href="https://creativecommons.org/licenses/by/3.0/">CC</a></div>
                    </div>
                    """.formatted(url, global.title(), global.body(), global.author());
        });
        return new NewsToonCreateJob(app.getBean(JobOperator.class), app.getBean(JobRepository.class),
                GenerationTestSupport.loopbackPolicy(server.getAddress().getPort(), app.getBean(AiUsage.class), settings),
                app.getBean(GmsRunGuard.class),
                new BatchArticles(policy, voices, rights), app.getBean(StoryboardGenerator.class),
                app.getBean(PanelImages.class), app.getBean(NewsToonPublisher.class),
                app.getBean(GenerationCheckpoint.class), "1024x1536", quality, artwork);
    }

    private void startServer() throws IOException {
        var png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(512, 768, BufferedImage.TYPE_INT_RGB), "png", png);
        var panel = JSON.writeValueAsBytes(Map.of("data", List.of(Map.of("b64_json",
                Base64.getEncoder().encodeToString(png.toByteArray())))));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            try (exchange) {
                scripts.incrementAndGet();
                var reply = JSON.createObjectNode().put("id", "test").put("model", "mock-news")
                        .put("object", "chat.completion").put("created", 1);
                reply.putArray("choices").addObject().put("index", 0).put("finish_reason", "stop")
                        .putObject("message").put("role", "assistant").put("content", script);
                var body = JSON.writeValueAsBytes(reply);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        com.sun.net.httpserver.HttpHandler imageHandler = exchange -> {
            try (exchange) {
                if (exchange.getRequestURI().getPath().endsWith("/edits")) {
                    var body = exchange.getRequestBody().readAllBytes();
                    edits.add(new String(body, StandardCharsets.ISO_8859_1));
                    prompts.add(new String(body, StandardCharsets.UTF_8));
                } else {
                    prompts.add(JSON.readTree(exchange.getRequestBody()).path("prompt").asString());
                }
                int cut = images.incrementAndGet();
                if (cut == 3 && waitForResponse != null) {
                    thirdCut.countDown();
                    try {
                        waitForResponse.await(15, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
                if (cut == failCut) {
                    // 공급자가 응답하기 전 별도 스레드에서 관리자가 보는 커밋된 상태를 읽는다.
                    duringThirdCut = app.getBean(BatchExecutionQuery.class)
                            .page(0, 1, NewsToonCreateJob.NAME, "STARTED").items().getFirst();
                    exchange.sendResponseHeaders(503, -1);
                    return;
                }
                if (revoke && cut == 2) {
                    settings.put("NEWSTOON_GMS_ENABLED", "false");
                }
                if (stale && cut == 4) {
                    db.update("UPDATE article SET source_revision = '15' WHERE source_article_key = '148977582'");
                }
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, panel.length);
                exchange.getResponseBody().write(panel);
            }
        };
        server.createContext("/v1/images/generations", imageHandler);
        server.createContext("/v1/images/edits", imageHandler);
        server.start();
    }

    @AfterAll
    void close() {
        if (launches != null) launches.close();
        if (server != null) server.stop(0);
        if (app != null) app.close();
    }

    @BeforeEach
    void reset() {
        for (String table : List.of("newstoon_cut", "newstoon", "article", "ai_usage")) {
            db.update("DELETE FROM " + table);
        }
        scripts.set(0);
        images.set(0);
        prompts.clear();
        edits.clear();
        reads = pages = failCut = 0;
        stale = revoke = false;
        waitForResponse = null;
        thirdCut = new CountDownLatch(1);
        settings.remove("NEWSTOON_IMAGE_TIMEOUT_SECONDS");
        duringThirdCut = null;
        settings.put("NEWSTOON_GMS_ENABLED", "true");
        script = sample.get("storyboard").toString().replace("MINJI", "TORI").replace("MARKET_GUIDE", "GOMI")
                .replace("민지", "토리").replace("상인", "곰이");
        policyFeed = List.of(policy("12"));
        globalFeed = List.of(global);
        GenerationTestSupport.authenticate("ROLE_ADMIN");
    }

    @AfterEach
    void logout() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @EnumSource(Provider.class)
    void defaultMockUsesOnlyLocalSamples(Provider provider) throws Exception {
        logout();
        var execution = app.getBean(NewsToonCreateJob.class).run(provider, DATE, null);
        assertResult(execution, "MOCK_COMPLETED", 4);
        assertEquals("MOCK", execution.getJobParameters().getString("mode"));
        assertEquals("TORI_CLAY", execution.getJobParameters().getString("artwork"));
        var directory = uploads.resolve("mock").resolve(execution.getExecutionContext().getString("mockDirectory"));
        try (var files = Files.list(directory)) {
            assertEquals(4, files.count());
        }
        assertEquals(0, count("article") + count("newstoon") + count("newstoon_cut") + count("ai_usage"));
    }

    @Test
    void eachPanelRepeatsTheSameDesignOnlyForVisibleCharacters() throws Exception {
        assertResult(job.run(POLICY_BRIEFING, DATE, Mode.GMS), "PUBLISHED", 4);
        assertEquals(4, prompts.size());
        var catalog = json("/comic-generation/presets.json");
        for (int i = 0; i < prompts.size(); i++) {
            String prompt = prompts.get(i);
            assertTrue(prompt.contains("무광 3D 클레이"));
            assertTrue(prompt.contains("산호색 타원 코"));
            for (var character : catalog.get("characters")) {
                String id = character.get("characterId").asString();
                assertEquals(id.equals("TORI") || (id.equals("GOMI") && i < 2),
                        prompt.contains(character.get("appearance").asString()), id);
            }
        }
    }

    @Test
    void retryKeepsDoodleCastEvenWhenServerDefaultChangesToClay() throws Exception {
        var reference = uploads.resolve("reference.png");
        ImageIO.write(new BufferedImage(80, 100, BufferedImage.TYPE_INT_RGB), "png", reference.toFile());
        var original = new String(Files.readAllBytes(reference), StandardCharsets.ISO_8859_1);
        script = script.replace("TORI", "DOOLY").replace("GOMI", "DOUNER")
                .replace("토리", "둘리").replace("곰이", "도우너");
        revoke = true;
        var first = createJob("low", ComicDuo.DOOLY_DOUNER).run(POLICY_BRIEFING, DATE, Mode.GMS);
        assertEquals(2, images.get());
        settings.put("NEWSTOON_GMS_ENABLED", "true");
        var retry = finished(launches.retry(first.getId(), Mode.GMS, false));
        assertEquals("PUBLISHED", retry.result());
        assertEquals(2, retry.generation().reusedCuts());
        assertEquals(4, prompts.size());
        assertEquals(4, edits.size());
        for (var body : edits) {
            assertTrue(body.contains("name=\"image\"; filename=\"reference.png\"") && body.contains(original));
            assertTrue(body.contains("name=\"n\"\r\n\r\n1\r\n"));
            assertFalse(body.contains(uploads.toString()));
        }
        for (int i = 0; i < prompts.size(); i++) {
            String prompt = prompts.get(i);
            assertTrue(prompt.contains("기준 그림 부분 편집"));
            assertTrue(prompt.contains("낙서 만화") && prompt.contains("하얀 동그란 코"));
            assertTrue(prompt.contains("검은 빗금") && prompt.contains("민둥머리"));
            assertTrue(prompt.contains("1픽셀") && prompt.contains("삐져나온 선"));
            assertEquals(i < 2, prompt.contains("갈매기 눈썹"));
            if (i < 2) {
                assertTrue(prompt.indexOf("DOUNER") < prompt.indexOf("DOOLY"));
                assertTrue(prompt.contains("흰 앞니 두 개"));
            }
            assertTrue(prompt.contains("하얀 혀 한 장"));
            assertEquals(i < 2, prompt.contains("빨간 공 모양 코"));
            assertFalse(prompt.contains("클레이") || prompt.contains("토리"));
        }
    }

    @Test
    void changedReferenceCannotBeMixedWithAlreadyGeneratedCuts() throws Exception {
        var file = uploads.resolve("reference.png").toFile();
        ImageIO.write(new BufferedImage(80, 100, BufferedImage.TYPE_INT_RGB), "png", file);
        script = script.replace("TORI", "DOOLY").replace("GOMI", "DOUNER")
                .replace("토리", "둘리").replace("곰이", "도우너");
        revoke = true;
        var first = createJob("low", ComicDuo.DOOLY_DOUNER).run(POLICY_BRIEFING, DATE, Mode.GMS);
        assertEquals(2, edits.size());
        settings.put("NEWSTOON_GMS_ENABLED", "true");
        ImageIO.write(new BufferedImage(82, 100, BufferedImage.TYPE_INT_RGB), "png", file);
        var retry = finished(launches.retry(first.getId(), Mode.GMS, false));
        assertEquals("UNSUPPORTED_REFERENCE", retry.failure().reason());
        assertEquals(2, images.get());
        assertEquals(1, scripts.get());
    }

    @Test
    void adminAndServerOptionsCheckedBeforePaidRequests() throws Exception {
        logout();
        assertFalse(job.gmsEnabled());
        var denied = job.run(POLICY_BRIEFING, DATE, Mode.GMS);
        assertResult(denied, "BLOCKED", 1);
        assertEquals("ADMIN_REQUIRED", denied.getExecutionContext().getString("reason"));
        assertEquals(0, reads);
        GenerationTestSupport.authenticate("ROLE_ADMIN");
        assertTrue(job.gmsEnabled());
        assertFalse(createJob("unsupported").gmsEnabled());
        var invalid = createJob("unsupported").run(POLICY_BRIEFING, DATE, Mode.GMS);
        assertResult(invalid, "BLOCKED", 1);
        assertEquals(0, reads);
        assertEquals("UNSUPPORTED_OPTION", invalid.getExecutionContext().getString("reason"));
        assertEquals(0, scripts.get() + images.get() + count("ai_usage"));
    }

    @ParameterizedTest
    @EnumSource(Provider.class)
    void emptySourceSkipsGeneration(Provider provider) throws Exception {
        policyFeed = globalFeed = List.of();
        var empty = job.run(provider, DATE, Mode.GMS);
        assertResult(empty, "NO_CANDIDATE", 1);
        assertEquals(1, empty.getExecutionContext().getInt("skip.EMPTY_SOURCE"));
        assertEquals(0, scripts.get() + images.get() + count("ai_usage"));
    }

    @ParameterizedTest
    @EnumSource(Provider.class)
    void publishOnlyOneAndSkipDuplicateOnNextRun(Provider provider) throws Exception {
        if (provider == GLOBAL_VOICES) {
            script = json("/storyboard/global-voices.json").toString();
            globalFeed = List.of(new Article("GLOBAL_VOICES", "other", null, "EN", global.title(),
                    "Republished from another site", global.publisher(), global.author(), global.publishedDate(),
                    global.sourceUrl(), null, null), global,
                    new Article("GLOBAL_VOICES", "urn:sample:2", null, "EN", "Next article",
                            "Another article about a library.", global.publisher(), global.author(),
                            global.publishedDate(), "https://globalvoices.org/2026/12/08/second/", null, null));
        } else {
            policyFeed = List.of(policy("12"), policy("13", "148977584"));
        }
        var published = job.run(provider, DATE, Mode.GMS);
        assertResult(published, "PUBLISHED", 4);
        assertEquals(4, published.getExecutionContext().getInt("completedCuts"));
        assertEquals(1, count("article"));
        assertEquals(4, count("newstoon_cut"));
        assertEquals(1, db.queryForObject("""
                SELECT COUNT(*) FROM newstoon WHERE batch_execution_id = ?
                  AND generation_source = 'GMS' AND category = ?
                """, Integer.class, published.getId(), provider == GLOBAL_VOICES ? "GLOBAL" : "POLICY"));
        assertEquals(5, db.queryForObject("""
                SELECT COUNT(*) FROM ai_usage u JOIN article a ON u.article_id = a.article_id
                WHERE u.batch_execution_id = ? AND u.generation_request_id = ?
                  AND u.outcome = 'SUCCESS' AND a.source_provider = ?
                """, Integer.class, published.getId(), published.getJobParameters().getString("requestId"), provider.name()));
        assertEquals(provider == GLOBAL_VOICES ? 3 : 2, published.getExecutionContext().getInt("collected"));
        assertEquals(provider == GLOBAL_VOICES ? "urn:sample:1" : "148977582",
                db.queryForObject("SELECT source_article_key FROM article", String.class));
        policyFeed = List.of(policy("12"), policy("12"));
        globalFeed = List.of(globalFeed.getFirst(), global, global);
        var again = job.run(provider, DATE, Mode.GMS);
        assertResult(again, "NO_CANDIDATE", 1);
        assertEquals(2, again.getExecutionContext().getInt("skip.DUPLICATE"));
        if (provider == GLOBAL_VOICES) {
            assertEquals(1, again.getExecutionContext().getInt("skip.REPRINT"));
            assertEquals(1, pages);
        }
        assertEquals(2, reads);
        assertEquals(1, scripts.get());
        assertEquals(4, images.get());
        assertEquals(5, count("ai_usage"));
        assertEquals(1, count("newstoon"));
    }

    @Test
    void excessiveInputBlocksGenerationBeforeDispatch() throws Exception {
        settings.put("NEWSTOON_STORYBOARD_MAX_INPUT_TOKENS", "1");
        try {
            var blocked = job.run(POLICY_BRIEFING, DATE, Mode.GMS);
            assertResult(blocked, "BLOCKED", 2);
            assertEquals("INPUT_LIMIT_EXCEEDED", blocked.getExecutionContext().getString("reason"));
            assertEquals(0, scripts.get() + images.get() + count("ai_usage"));
        } finally {
            settings.remove("NEWSTOON_STORYBOARD_MAX_INPUT_TOKENS");
        }
    }

    @Test
    void serverRevocationDuringImagesStopsBeforeNextCall() throws Exception {
        revoke = true;
        var denied = job.run(POLICY_BRIEFING, DATE, Mode.GMS);
        assertResult(denied, "BLOCKED", 3);
        assertEquals("GMS_DISABLED", denied.getExecutionContext().getString("reason"));
        assertEquals(2, denied.getExecutionContext().getInt("completedCuts"));
        assertEquals(1, scripts.get());
        assertEquals(2, images.get());
        assertEquals(0, count("newstoon") + count("article"));
    }

    @Test
    void invalidScriptDoesNotTriggerImagesOrPublishFallback() throws Exception {
        script = "private-invalid-response";
        var failed = job.run(POLICY_BRIEFING, DATE, Mode.GMS);
        assertResult(failed, "FAILED", 2);
        assertEquals("INVALID_RESPONSE", failed.getExecutionContext().getString("reason"));
        assertEquals(1, scripts.get());
        assertEquals(0, images.get());
        assertEquals(0, count("newstoon") + count("article"));
        assertFalse(failed.getExitStatus().getExitDescription().contains(script));
    }

    @Test
    void skipsInvalidResponseAndPublishesTheNextEligibleArticle() throws Exception {
        var valid = script;
        script = "invalid-response";
        var failed = job.run(POLICY_BRIEFING, DATE, Mode.GMS);
        assertEquals("INVALID_RESPONSE", failed.getExecutionContext().getString("reason"));

        script = valid;
        policyFeed = List.of(policy("12"), policy("13", "148977584"));
        var next = job.run(POLICY_BRIEFING, DATE, Mode.GMS);
        assertResult(next, "PUBLISHED", 4);
        assertEquals(1, next.getExecutionContext().getInt("skip.INVALID_RESPONSE"));
        assertEquals("148977584", db.queryForObject("SELECT source_article_key FROM article", String.class));
        assertEquals(2, scripts.get());
        assertEquals(4, images.get());
    }

    @Test
    void thirdGlobalPanelFailureLeavesNoPartialFeed() throws Exception {
        script = json("/storyboard/global-voices.json").toString();
        failCut = 3;
        var failed = job.run(GLOBAL_VOICES, DATE, Mode.GMS);
        assertResult(failed, "FAILED", 3);
        assertEquals(2, failed.getExecutionContext().getInt("completedCuts"));
        assertEquals(4, failed.getExecutionContext().getInt("attempts"));
        assertNotNull(duringThirdCut);
        assertEquals(Long.toString(failed.getId()), duringThirdCut.executionId());
        assertEquals(BatchStatus.STARTED, duringThirdCut.status());
        assertNull(duringThirdCut.endedAt());
        var active = duringThirdCut.generation();
        assertEquals(2, active.completedCuts());
        assertEquals("IN_PROGRESS", active.validationStatus());
        assertEquals(BatchStatus.COMPLETED, active.storyboardStatus());
        assertEquals("NEW", active.selection());
        assertFalse(active.published());
        assertEquals(AiUsage.Outcome.PENDING, active.calls().getLast().outcome());
        var stopped = app.getBean(BatchExecutionQuery.class).detail(failed.getId()).orElseThrow();
        assertEquals(3, stopped.failure().cut());
        assertEquals("images", stopped.failure().step());
        assertEquals("REQUEST_FAILED", stopped.failure().reason());
        assertEquals(AiUsage.Outcome.REQUEST_FAILED, stopped.generation().calls().getLast().outcome());
        assertEquals("INCOMPLETE", stopped.generation().validationStatus());
        assertEquals(1, scripts.get());
        assertEquals(3, images.get());
        assertEquals(0, count("article") + count("newstoon") + count("newstoon_cut"));
    }

    @Test
    void failedCorrectionRetainsPublishedVersionAndRecordsPartialUsage() throws Exception {
        var original = job.run(POLICY_BRIEFING, DATE, Mode.GMS);
        assertResult(original, "PUBLISHED", 4);
        var before = visible();
        policyFeed = List.of(policy("13"));
        images.set(0);
        failCut = 3;
        var failed = job.run(POLICY_BRIEFING, DATE, Mode.GMS);
        assertResult(failed, "FAILED", 3);
        assertEquals(2, failed.getExecutionContext().getInt("completedCuts"));
        assertEquals(3, failed.getExecutionContext().getInt("failedCut"));
        assertEquals("images", failed.getExecutionContext().getString("failedStep"));
        assertEquals(3, images.get());
        assertEquals(2, scripts.get());
        assertEquals(9, count("ai_usage"));
        assertEquals(before, visible());
        assertEquals("12", db.queryForObject("SELECT source_revision FROM article", String.class));
    }

    @Test
    void newerCorrectionReplacesOneToonAndRejectsOlderRevisions() throws Exception {
        var first = job.run(POLICY_BRIEFING, DATE, Mode.GMS);
        var before = visible();
        policyFeed = List.of(policy("13"));
        var corrected = job.run(POLICY_BRIEFING, DATE, Mode.GMS);
        assertResult(corrected, "PUBLISHED", 4);
        assertEquals("CORRECTION", corrected.getExecutionContext().getString("selection"));
        assertEquals(first.getExecutionContext().getLong("toonId"), corrected.getExecutionContext().getLong("toonId"));
        assertNotEquals(before, visible());
        assertEquals("13", db.queryForObject("SELECT source_revision FROM article", String.class));
        assertEquals(1, count("newstoon"));
        assertEquals(4, count("newstoon_cut"));
        policyFeed = List.of(policy("12"));
        var outdated = job.run(POLICY_BRIEFING, DATE, Mode.GMS);
        assertResult(outdated, "NO_CANDIDATE", 1);
        assertEquals(1, outdated.getExecutionContext().getInt("skip.OUTDATED_REVISION"));
        assertEquals(2, scripts.get());
        assertEquals(8, images.get());
        assertEquals(10, count("ai_usage"));
    }

    @Test
    void staleCorrectionCannotReplaceTheLatestPublication() throws Exception {
        assertResult(job.run(POLICY_BRIEFING, DATE, Mode.GMS), "PUBLISHED", 4);
        var before = visible();
        images.set(0);
        long previousFolders = storedFolders();
        stale = true;
        policyFeed = List.of(policy("13"));
        var failed = job.run(POLICY_BRIEFING, DATE, Mode.GMS);
        assertResult(failed, "FAILED", 4);
        assertEquals("publish", failed.getExecutionContext().getString("failedStep"));
        assertEquals("15", db.queryForObject("SELECT source_revision FROM article", String.class));
        assertEquals(before, visible());
        assertEquals(previousFolders, storedFolders());
    }

    @Test
    void serverLimitBlocksAsyncCollectionAndDispatch() throws Exception {
        settings.put("NEWSTOON_GMS_MAX_IMAGES", "5");
        try {
            var result = finished(launches.start(POLICY_BRIEFING, Mode.GMS, DATE, null));
            assertEquals("INVALID_RUN_LIMIT", result.failure().reason());
            assertEquals(0, reads + scripts.get() + images.get() + count("ai_usage"));
        } finally {
            settings.put("NEWSTOON_GMS_MAX_IMAGES", "4");
        }
    }

    @Test
    void concurrentRequestsHaveOneExecutionAndCanReadWhileImagesArePending() throws Exception {
        waitForResponse = new CountDownLatch(1);
        String key = java.util.UUID.randomUUID().toString();
        var start = new java.util.concurrent.CyclicBarrier(2);
        try (var clicks = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<BatchLaunchService.Receipt> submit = () -> {
                GenerationTestSupport.authenticate("ROLE_ADMIN");
                try {
                    start.await(5, TimeUnit.SECONDS);
                    return launches.start(POLICY_BRIEFING, Mode.GMS, DATE, key);
                } finally {
                    SecurityContextHolder.clearContext();
                }
            };
            var first = clicks.submit(submit);
            var second = clicks.submit(submit);
            var receipt = first.get(5, TimeUnit.SECONDS);
            assertEquals(receipt, second.get(5, TimeUnit.SECONDS));
            assertTrue(thirdCut.await(8, TimeUnit.SECONDS));
            var current = app.getBean(BatchExecutionQuery.class).detail(Long.parseLong(receipt.executionId())).orElseThrow();
            assertEquals(BatchStatus.STARTED, current.status());
            assertEquals(2, current.generation().completedCuts());
            assertFalse(current.generation().reviewRequired());
            var rejected = assertThrows(BatchLaunchService.Rejected.class,
                    () -> launches.start(POLICY_BRIEFING, Mode.GMS, DATE, null));
            assertEquals("ALREADY_RUNNING", rejected.getMessage());
            assertEquals(receipt.executionId(), rejected.executionId.toString());
            waitForResponse.countDown();
            assertEquals("PUBLISHED", finished(receipt).result());
            assertEquals(1, scripts.get());
            assertEquals(4, images.get());
        } finally {
            waitForResponse.countDown();
        }
    }

    @Test
    void timeoutRequiresConfirmationAndOnlyResendsTheMissingPanels() throws Exception {
        settings.put("NEWSTOON_IMAGE_TIMEOUT_SECONDS", "1");
        waitForResponse = new CountDownLatch(1);
        BatchExecutionView failed;
        try {
            failed = finished(launches.start(POLICY_BRIEFING, Mode.GMS, DATE, null));
        } finally {
            waitForResponse.countDown();
            settings.remove("NEWSTOON_IMAGE_TIMEOUT_SECONDS");
        }
        assertEquals(3, failed.failure().cut());
        assertTrue(failed.generation().reviewRequired());
        long id = Long.parseLong(failed.executionId());
        var review = assertThrows(BatchLaunchService.Rejected.class, () -> launches.retry(id, Mode.GMS, false));
        assertEquals("REVIEW_REQUIRED", review.getMessage());
        var separate = finished(launches.start(POLICY_BRIEFING, Mode.GMS, DATE, null));
        assertEquals("RETRY_REQUIRED", separate.failure().reason());
        assertEquals(failed.executionId(), separate.generation().retryExecutionId());
        assertEquals(3, images.get());
        var retry = finished(launches.retry(id, Mode.GMS, true));
        assertEquals("PUBLISHED", retry.result());
        assertEquals(failed.executionId(), retry.rootExecutionId());
        assertEquals(failed.executionId(), retry.previousExecutionId());
        assertEquals(2, retry.generation().reusedCuts());
        assertEquals(4, retry.generation().completedCuts());
        assertEquals(2, retry.generation().attempts());
        assertEquals(List.of(3, 4), retry.generation().calls().stream().map(BatchExecutionView.Call::cutNo).toList());
        assertEquals(1, scripts.get());
        assertEquals(5, images.get());
        assertEquals(1, count("newstoon"));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM ai_usage WHERE outcome = 'REQUEST_FAILED' "
                + "AND not_sent_confirmed_at IS NOT NULL AND not_sent_confirmed_by IS NOT NULL", Integer.class));
        assertEquals(1, db.queryForObject("SELECT COUNT(DISTINCT generation_request_id) FROM ai_usage", Integer.class));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM generation_checkpoint WHERE request_id IN "
                + "(SELECT generation_request_id FROM ai_usage)", Integer.class));
    }

    @Test
    void retryNeverSwitchesToAnotherArticleAndTracksTheEntireChain() throws Exception {
        revoke = true;
        var first = job.run(POLICY_BRIEFING, DATE, Mode.GMS);
        settings.put("NEWSTOON_GMS_ENABLED", "true");
        policyFeed = List.of(policy("13"));
        var changed = finished(launches.retry(first.getId(), Mode.GMS, false));
        assertEquals("ARTICLE_CHANGED", changed.failure().reason());
        assertEquals(2, images.get());
        policyFeed = List.of(policy("13"), policy("12"));
        var retry = finished(launches.retry(Long.parseLong(changed.executionId()), Mode.GMS, false));
        assertEquals("PUBLISHED", retry.result());
        assertEquals(Long.toString(first.getId()), retry.rootExecutionId());
        assertEquals(changed.executionId(), retry.previousExecutionId());
        assertEquals(1, scripts.get());
        assertEquals(4, images.get());
    }

    @Test
    void missingSavedPanelAndInvalidResponseCannotCausePaidResends() throws Exception {
        revoke = true;
        var first = job.run(POLICY_BRIEFING, DATE, Mode.GMS);
        db.update("DELETE FROM generation_checkpoint WHERE request_id = ? AND part = 2",
                first.getJobParameters().getString("requestId"));
        settings.put("NEWSTOON_GMS_ENABLED", "true");
        var retry = finished(launches.retry(first.getId(), Mode.GMS, false));
        assertEquals("CHECKPOINT_MISSING", retry.failure().reason());
        assertEquals(2, images.get());
        policyFeed = List.of(policy("13"));
        script = "invalid";
        var invalid = job.run(POLICY_BRIEFING, DATE, Mode.GMS);
        assertThrows(BatchLaunchService.Rejected.class, () -> launches.retry(invalid.getId(), Mode.GMS, true));
        assertEquals(2, scripts.get());
    }

    private BatchExecutionView finished(BatchLaunchService.Receipt receipt) throws InterruptedException {
        var query = app.getBean(BatchExecutionQuery.class);
        for (int i = 0; i < 300; i++) {
            var detail = query.detail(Long.parseLong(receipt.executionId())).orElseThrow();
            if (detail.endedAt() != null) return detail;
            Thread.sleep(50);
        }
        return fail("배치가 시간 내에 종료되지 않았습니다.");
    }

    private long storedFolders() throws IOException {
        try (var directories = Files.list(uploads.resolve("images/toons"))) {
            return directories.count();
        }
    }

    private List<Map<String, Object>> visible() {
        return db.queryForList("""
                SELECT n.toon_id, n.batch_execution_id, c.cut_order, c.image_url, c.caption_text
                FROM newstoon n JOIN newstoon_cut c ON n.toon_id = c.toon_id ORDER BY c.cut_order
                """);
    }

    private void assertResult(JobExecution actual, String expected, int steps) {
        var status = expected.equals("FAILED") || expected.equals("BLOCKED") ? BatchStatus.FAILED : BatchStatus.COMPLETED;
        assertEquals(status, actual.getStatus(), () -> actual.getExecutionContext().toString());
        var saved = app.getBean(JobRepository.class).getJobExecution(actual.getId());
        assertNotNull(saved);
        assertEquals(expected, saved.getExecutionContext().getString("result"));
        assertEquals(steps, saved.getStepExecutions().size());
        var attempts = db.queryForObject("SELECT COUNT(*) FROM ai_usage WHERE batch_execution_id = ?",
                Integer.class, actual.getId());
        assertEquals(attempts, saved.getExecutionContext().getInt("attempts"));
        assertEquals(expected, actual.getExecutionContext().getString("result"));
        assertFalse(saved.getExecutionContext().toString().contains("sample-only"));
        assertFalse(saved.getExecutionContext().toString().contains(global.title()));

        var view = app.getBean(BatchExecutionQuery.class).detail(actual.getId()).orElseThrow();
        assertEquals(expected, view.result());
        assertEquals(status, view.status());
        assertEquals(steps, view.steps().size());
        var generation = view.generation();
        assertEquals(attempts, generation.attempts());
        assertEquals(saved.getExecutionContext().getInt("completedCuts"), generation.completedCuts());
        assertEquals("PUBLISHED".equals(expected), generation.published());
        if (generation.published()) {
            assertEquals(Long.toString(saved.getExecutionContext().getLong("toonId")), generation.toonId());
            assertEquals("PASSED", generation.validationStatus());
        } else {
            assertNull(generation.toonId());
        }
        if (status == BatchStatus.FAILED) {
            assertEquals(saved.getExecutionContext().getString("reason"), view.failure().reason());
        }
        if ("NO_CANDIDATE".equals(expected)) {
            assertFalse(generation.skipped().isEmpty());
            assertEquals(0, generation.attempts());
        }
        String body = JSON.writeValueAsString(view);
        assertFalse(body.contains("sample-only") || body.contains("sample-image") || body.contains(global.title())
                || body.contains("private-invalid-response") || body.contains("mockDirectory"));
    }

    private int count(String table) {
        return db.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private Article policy(String revision) {
        return policy(revision, "148977582");
    }

    private Article policy(String revision, String key) {
        var source = sample.at("/request/article");
        var body = source.get("evidence").valueStream().map(e -> e.get("text").asString())
                .collect(Collectors.joining("\n"));
        return new Article("POLICY_BRIEFING", key, revision, "KO", source.get("title").asString(),
                body, source.get("publisher").asString(), null, DATE, source.get("url").asString().replace("148977582", key),
                "KOGL_1", source.at("/license/url").asString());
    }

    private JsonNode json(String path) throws IOException {
        try (var input = getClass().getResourceAsStream(path)) {
            return JSON.readTree(Objects.requireNonNull(input));
        }
    }
}
