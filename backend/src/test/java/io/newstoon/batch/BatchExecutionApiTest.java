package io.newstoon.batch;

import io.newstoon.NewsToonApplication;
import io.newstoon.ai.AiUsage;
import io.newstoon.ai.GenerationPolicy.Mode;
import io.newstoon.ai.GenerationPolicy.Source;
import io.newstoon.ai.GenerationTestSupport;
import io.newstoon.batch.NewsToonCreateJob.Provider;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.boot.Banner;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class BatchExecutionApiTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String API = "/api/admin/batch/executions";
    private static final String SECRET = "private-sample-not-for-response";
    private ConfigurableApplicationContext app;
    private HttpClient http;
    private URI base;
    private String admin;
    private String reader;
    private long beforeRestart;
    private long interrupted;
    private NewsToonCreateJob job;
    @TempDir static Path uploads;

    @BeforeAll
    void open() throws Exception {
        // CLI로 만든 이력을 웹 서버 재기동 후에도 같은 ID로 조회할 수 있어야 한다.
        String db = "--spring.datasource.url=jdbc:h2:file:" + uploads.resolve("db");
        try (var cli = GenerationTestSupport.testApplication(db, "--NEWSTOON_UPLOAD_ROOT=" + uploads)) {
            beforeRestart = cli.getBean(NewsToonCreateJob.class)
                    .run(Provider.POLICY_BRIEFING, LocalDate.now(), Mode.MOCK).getId();
            // 시작과 전송 예약을 커밋한 직후 중단된 상태를 남긴다. 외부 통신은 없다.
            var jobs = cli.getBean(JobRepository.class);
            var requestId = AiUsage.Generation.create().requestId();
            var params = new JobParametersBuilder().addString("requestId", requestId).addString("mode", "GMS")
                    .addString("provider", "POLICY_BRIEFING").addLocalDate("date", LocalDate.now()).toJobParameters();
            var instance = jobs.createJobInstance(NewsToonCreateJob.NAME, params);
            interrupted = jobs.createJobExecution(instance, params, new ExecutionContext()).getId();
            var attempt = AiUsage.Attempt.create(new AiUsage.Generation(requestId, interrupted),
                    new AiUsage.ArticleRef("POLICY_BRIEFING", "42", "1", null), AiUsage.Call.storyboard("mock-news"));
            assertTrue(cli.getBean(AiUsage.class).begin(attempt, Mode.GMS, Source.GMS, false));
        }
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        app = new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).bannerMode(Banner.Mode.OFF)
                .properties("logging.level.root=WARN", "spring.config.location=classpath:/,classpath:/config/")
                .run(db, "--server.port=0", "--NEWSTOON_UPLOAD_ROOT=" + uploads,
                        "--logging.level.org.springframework.batch.core.step.AbstractStep=OFF");
        http = HttpClient.newHttpClient();
        base = URI.create("http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port"));
        job = app.getBean(NewsToonCreateJob.class);
        reader = token("member@example.org", false);
        admin = token("operator@example.org", true);
    }

    @AfterAll
    void close() {
        if (http != null) http.close();
        if (app != null) app.close();
    }

    @Test
    void onlyAdministratorsCanReadListAndDetail() throws Exception {
        for (var path : List.of("", "/1")) {
            assertEquals("AUTH_REQUIRED", get(path, null, 401).path("code").asString());
            assertEquals("ACCESS_DENIED", get(path, reader, 403).path("code").asString());
        }
    }

    @Test
    void rejectsBadFiltersAndUnknownExecution() throws Exception {
        for (String suffix : List.of("?page=-1", "?size=51", "?size=0", "?page=0&page=1", "?jobName=",
                "?status=INVALID", "?status=FAILED&status=STARTED", "/0", "/abc", "/9223372036854775808")) {
            assertEquals("INVALID_PARAMETER", get(suffix, admin, 400).path("code").asString());
        }
        assertEquals("EXECUTION_NOT_FOUND", get("/9223372036854775807", admin, 404).path("code").asString());
        var empty = get("?jobName=notRegistered", admin, 200);
        assertTrue(empty.path("items").isEmpty());
        assertFalse(empty.path("hasNext").asBoolean());
        assertEquals(0, empty.path("totalElements").asLong());
    }

    @Test
    @Order(1)
    void newestFirstPaginationAndMockDetailsMatch() throws Exception {
        var second = job.run(Provider.GLOBAL_VOICES, LocalDate.now(), Mode.MOCK);
        String filter = "?jobName=" + NewsToonCreateJob.NAME + "&status=COMPLETED&size=1";
        var page = get(filter, admin, 200);
        assertTrue(page.path("hasNext").asBoolean());
        assertEquals(2, page.path("totalElements").asLong());
        var detail = get("/" + second.getId(), admin, 200);
        assertEquals(detail, page.at("/items/0"));
        assertEquals("MOCK_COMPLETED", detail.get("result").asString());
        assertFalse(detail.get("startedAt").isNull() || detail.get("endedAt").isNull());
        assertEquals(4, detail.path("steps").size());
        assertEquals("collect", detail.at("/steps/0/name").asString());
        assertEquals(1, detail.at("/steps/0/readCount").asInt());
        assertEquals(4, detail.at("/steps/2/writeCount").asInt());
        var generation = detail.get("generation");
        assertEquals("MOCK", generation.get("mode").asString());
        assertEquals("GLOBAL_VOICES", generation.get("provider").asString());
        assertEquals("NEW", generation.get("selection").asString());
        assertEquals("COMPLETED", generation.get("storyboardStatus").asString());
        assertEquals(4, generation.get("completedCuts").asInt());
        assertEquals("PASSED", generation.get("validationStatus").asString());
        assertFalse(generation.get("published").asBoolean());
        assertEquals(0, generation.get("attempts").asInt());
        assertTrue(generation.get("calls").isEmpty());
        assertFalse(detail.toString().contains(second.getExecutionContext().getString("mockDirectory")));
        var next = get(filter + "&page=1", admin, 200);
        assertEquals(Long.toString(beforeRestart), next.at("/items/0/executionId").asString());
        assertFalse(next.get("hasNext").asBoolean());
        assertEquals(next.at("/items/0"), get("/" + beforeRestart, admin, 200));
        assertTrue(get(filter + "&page=2147483647", admin, 200).get("items").isEmpty());
    }

    @Test
    void blockedBeforeDispatchIsNotCountedAsAnAttempt() throws Exception {
        // 테스트 스레드는 관리자 컨텍스트가 없으므로 실제 기사 수집 전에 차단된다.
        var blocked = job.run(Provider.POLICY_BRIEFING, LocalDate.now(), Mode.GMS);
        var detail = get("/" + blocked.getId(), admin, 200);
        assertEquals("BLOCKED", detail.get("result").asString());
        assertEquals("FAILED", detail.get("status").asString());
        assertEquals("ADMIN_REQUIRED", detail.at("/failure/reason").asString());
        assertEquals("collect", detail.at("/failure/step").asString());
        assertEquals(0, detail.at("/generation/attempts").asInt());
        assertTrue(detail.at("/generation/calls").isEmpty());
    }

    @Test
    void genericJobShowsRunningThenFailedWithoutRawParametersOrErrors() throws Exception {
        // 집계 구현과 무관한 테스트 Job으로 공통 조회 계약을 확인한다.
        var repository = app.getBean(JobRepository.class);
        String name = "dailyStatsTestJob";
        var running = new AtomicReference<JsonNode>();
        var step = new StepBuilder("aggregate", repository).tasklet((contribution, context) -> {
            var execution = contribution.getStepExecution().getJobExecution();
            execution.getExecutionContext().putString("reason", SECRET);
            execution.getExecutionContext().putString("article", SECRET);
            running.set(get("?jobName=" + name + "&status=STARTED", admin, 200).at("/items/0"));
            throw new IllegalStateException(SECRET);
        }).build();
        var stats = new JobBuilder(name, repository).start(step).build();
        var params = new JobParametersBuilder().addString("apiKey", SECRET).toJobParameters();
        JobExecution execution = app.getBean(JobOperator.class).start(stats, params);
        assertNotNull(running.get());
        assertEquals("STARTED", running.get().get("status").asString());
        assertTrue(running.get().get("endedAt").isNull());
        assertEquals("STARTED", running.get().at("/steps/0/status").asString());
        var failed = get("/" + execution.getId(), admin, 200);
        assertEquals(failed, get("?jobName=" + name + "&status=FAILED", admin, 200).at("/items/0"));
        assertEquals(name, failed.get("jobName").asString());
        assertTrue(failed.get("generation").isNull());
        assertEquals("FAILED", failed.get("result").asString());
        assertEquals("aggregate", failed.at("/failure/step").asString());
        assertEquals("PROCESSING_FAILED", failed.at("/failure/reason").asString());
        assertFalse(failed.get("endedAt").isNull());
        assertFalse(failed.toString().contains("IllegalStateException"));
    }

    @Test
    void interruptedExecutionAfterFileRestartStillNeedsConfirmation() throws Exception {
        var detail = get("/" + interrupted, admin, 200);
        assertEquals("FAILED", detail.get("status").asString());
        assertTrue(detail.at("/generation/reviewRequired").asBoolean());
        assertEquals("PENDING", detail.at("/generation/calls/0/outcome").asString());
        var response = launch("/api/batch/executions/" + interrupted + "/retry", Map.of("mode", "GMS"), admin, null, 409);
        assertEquals("REVIEW_REQUIRED", response.path("code").asString());
    }

    @Test
    void manualEndpointsRequireAdminAndRejectOverrides() throws Exception {
        String options = "/api/batch/options";
        read(options, null, 401);
        read(options, reader, 403);
        assertEquals(JSON.readTree("{\"gmsEnabled\":false}"), read(options, admin, 200));
        for (String path : List.of("/api/batch/run", "/api/batch/executions/1/retry")) {
            launch(path, Map.of(), null, null, 401);
            launch(path, Map.of(), reader, null, 403);
        }
        for (var body : List.of(Map.of(), Map.of("provider", "UNKNOWN"), Map.of("provider", "GLOBAL_VOICES", "mode", "LOCAL"),
                Map.of("provider", "GLOBAL_VOICES", "count", 2), Map.of("provider", "GLOBAL_VOICES", "baseUrl", SECRET),
                Map.of("provider", "POLICY_BRIEFING", "model", SECRET), Map.of("provider", "GLOBAL_VOICES", "mode", 1))) {
            launch("/api/batch/run", body, admin, null, 400);
        }
        launch("/api/batch/run", """
                {"provider":"GLOBAL_VOICES","mode":"MOCK","mode":"GMS"}
                """, admin, null, 400);
        launch("/api/batch/run", """
                {"provider":"GLOBAL_VOICES"} {}
                """, admin, null, 400);
        launch("/api/batch/executions/1/retry", Map.of("confirmNotSent", "true"), admin, null, 400);
        launch("/api/batch/executions/99999/retry", Map.of(), admin, null, 404);
        launch("/api/batch/run", Map.of("provider", "GLOBAL_VOICES"), admin, "bad-key", 400);
    }

    @Test
    void defaultMockReturnsLocationAndKeySurvivesCompletion() throws Exception {
        var key = java.util.UUID.randomUUID().toString();
        var mock = Map.of("provider", "GLOBAL_VOICES");
        var receipt = launch("/api/batch/run", mock, admin, key, 202);
        String id = receipt.path("executionId").asString();
        assertEquals(id, receipt.get("rootExecutionId").asString());
        assertTrue(receipt.get("previousExecutionId").isNull());
        var detail = finished(id);
        assertEquals("MOCK_COMPLETED", detail.get("result").asString());
        assertEquals("MOCK", detail.at("/generation/mode").asString());
        assertEquals(receipt, launch("/api/batch/run", mock, admin, key, 202));
        launch("/api/batch/run", Map.of("provider", "POLICY_BRIEFING"), admin, key, 409);
        launch("/api/batch/executions/" + id + "/retry", Map.of(), admin, null, 409);
    }

    @Test
    void disabledGmsHasNoCallsAndRetryUsesTheOriginalExecution() throws Exception {
        var receipt = launch("/api/batch/run", Map.of("provider", "POLICY_BRIEFING", "mode", "GMS"), admin, null, 202);
        String id = receipt.path("executionId").asString();
        var detail = finished(id);
        assertEquals("GMS_DISABLED", detail.at("/failure/reason").asString());
        assertEquals(0, detail.at("/generation/attempts").asInt());
        String path = "/api/batch/executions/" + id + "/retry";
        launch(path, Map.of(), admin, null, 409);
        launch(path, Map.of("mode", "GMS", "confirmNotSent", true), admin, null, 409);
        var retry = launch(path, Map.of("mode", "GMS"), admin, null, 202);
        assertNotEquals(id, retry.get("executionId").asString());
        var next = finished(retry.get("executionId").asString());
        assertEquals(id, next.get("rootExecutionId").asString());
        assertEquals(id, next.get("previousExecutionId").asString());
        assertEquals("GMS_DISABLED", next.at("/failure/reason").asString());
        assertEquals("ALREADY_RETRIED", launch(path, Map.of("mode", "GMS"), admin, null, 409).get("code").asString());
    }

    private JsonNode finished(String id) throws Exception {
        for (int i = 0; i < 200; i++) {
            var detail = get("/" + id, admin, 200);
            if (!detail.get("endedAt").isNull()) return detail;
            Thread.sleep(50);
        }
        return fail("배치가 시간 내에 종료되지 않았습니다.");
    }

    private JsonNode launch(String path, Object body, String bearer, String key, int status) throws Exception {
        var request = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body instanceof String raw ? raw : JSON.writeValueAsString(body)));
        if (bearer != null) request.header("Authorization", "Bearer " + bearer);
        if (key != null) request.header("Idempotency-Key", key);
        var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), path + " " + response.body());
        assertFalse(response.body().contains(SECRET));
        var json = JSON.readTree(response.body());
        if (status == 202) {
            assertEquals(API + "/" + json.get("executionId").asString(), response.headers().firstValue("Location").orElseThrow());
        }
        return json;
    }

    private String token(String email, boolean elevate) throws Exception {
        var credentials = Map.of("email", email, "password", "test-password-16", "nickname", "테스트");
        post("/api/auth/signup", credentials, 201);
        if (elevate) {
            app.getBean(JdbcTemplate.class).update("UPDATE users SET role = 'ADMIN' WHERE email = ?", email);
        }
        return post("/api/auth/login", credentials, 200).get("accessToken").asString();
    }

    private JsonNode post(String path, Object body, int status) throws Exception {
        var request = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body))).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), path);
        return JSON.readTree(response.body());
    }

    private JsonNode get(String path, String bearer, int status) throws Exception {
        return read(API + path, bearer, status);
    }

    private JsonNode read(String path, String bearer, int status) throws Exception {
        var request = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(10));
        if (bearer != null) request.header("Authorization", "Bearer " + bearer);
        var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), path);
        assertFalse(response.body().contains(SECRET));
        return JSON.readTree(response.body());
    }
}
