package io.newstoon.seed;

import io.newstoon.ai.AiUsageMapper;
import io.newstoon.batch.NewsToonCreateJob;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import tools.jackson.databind.JsonNode;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AdminUsageApiTest extends InteractionApiFixture {
    private static final String API = "/api/admin/ai/usage";
    private static final String RANGE = "?from=2026-12-09&to=2026-12-10";
    private static final String REQUEST = UUID.randomUUID().toString();
    private String admin;
    private long blocked;

    @BeforeAll
    void setup() throws Exception {
        register("operator");
        db.update("UPDATE users SET role='ADMIN' WHERE email='operator@example.org'");
        admin = send("/api/auth/login", null,
                """
                {"email":"operator@example.org","password":"local-test-only"}
                """, 200).get("accessToken").asString();
        assertEquals(0, read("").at("/summary/attempts").asInt());

        attempt(90, REQUEST, "GMS", null, "08T14:59:59", "REQUEST_FAILED", null, null);
        db.update("UPDATE ai_usage SET not_sent_confirmed_at=CURRENT_TIMESTAMP WHERE batch_execution_id=90");
        attempt(91, REQUEST, "GMS", null, "08T15:00:00", "SUCCESS", "CREDIT", "0");
        attempt(91, REQUEST, "GMS", 1, "09T15:00:00", "SUCCESS", "USD", "0.00125");
        attempt(91, REQUEST, "GMS", 2, "10T14:59:59", "INVALID_RESPONSE", null, null);
        attempt(92, id(), "GMS", null, "10T15:00:00", "SUCCESS", "USD", "8");
        attempt(93, id(), "GMS", null, "09T04:00:00", "REQUEST_FAILED", null, null);
        for (String provider : List.of("MOCK", "PREGENERATED", "LOCAL")) {
            attempt(94, id(), provider, null, "09T01:00:00", "SUCCESS", "USD", "500");
        }
        blocked = stop("GMS", "BLOCKED", "CREDIT_UNVERIFIED");
        stop("GMS", "FAILED", "PRIVATE");
        stop("MOCK", "BLOCKED", "GMS_DISABLED");
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }

    private void attempt(long execution, String request, String provider, Integer cut, String time,
                         String outcome, String unit, String cost) {
        String purpose = cut == null ? "STORYBOARD" : "IMAGE";
        db.update("""
                INSERT INTO ai_usage(attempt_id, operation_id, generation_request_id, batch_execution_id,
                    source_provider, source_article_key, article_id, purpose, cut_no, provider, requested_model,
                    started_at, outcome, input_tokens, output_tokens, total_tokens, image_count, price_version,
                    price_unit, currency, unit_price, estimated_cost, cost_status)
                VALUES (?, ?, ?, ?, ?, 'PRIVATE', ?, ?, ?, ?, ?, ?, ?, 2, 3, 5, ?, 'test', 'TOKEN', ?, 1, ?, ?)
                """, id(), request + ":" + purpose + (cut == null ? "" : ":" + cut), request, execution,
                execution == 93 ? "GLOBAL_VOICES" : "POLICY_BRIEFING", execution == 91 ? 9007199254740993L : null,
                purpose, cut, provider, cut == null ? "text-1" : "img-1",
                OffsetDateTime.parse("2026-12-" + time + "Z"), outcome, cut == null ? null : 1,
                unit, cost == null ? null : new java.math.BigDecimal(cost), cost == null ? "UNKNOWN" : "ESTIMATED");
    }

    private long stop(String mode, String result, String reason) throws Exception {
        var jobs = app.getBean(JobRepository.class);
        var params = new JobParametersBuilder().addString("requestId", id()).addString("mode", mode)
                .addString("provider", "POLICY_BRIEFING").toJobParameters();
        var job = jobs.createJobExecution(jobs.createJobInstance(NewsToonCreateJob.NAME, params),
                params, new ExecutionContext());
        job.getExecutionContext().putString("result", result);
        job.getExecutionContext().putString("reason", reason);
        job.getExecutionContext().putString("prompt", "PRIVATE");
        jobs.updateExecutionContext(job);
        job.setStatus(BatchStatus.FAILED);
        job.setEndTime(LocalDateTime.ofInstant(OffsetDateTime.parse("2026-12-09T10:00:00Z").toInstant(),
                ZoneId.systemDefault()));
        jobs.update(job);
        return job.getId();
    }

    private JsonNode read(String query) throws Exception {
        var response = send(API + RANGE + query, admin, null, 200);
        assertFalse(response.toString().contains("PRIVATE"));
        assertFalse(response.toString().contains(REQUEST));
        return response;
    }

    @Test
    void checksAccessAndParameters() throws Exception {
        send(API + RANGE, null, null, 401);
        send(API + RANGE, first, null, 403);
        for (String query : List.of("", "?from=2026-12-09&to=2026-12-08", "?from=2026-02-29&to=2026-03-01",
                "?from=2026-12-01&to=2027-01-01", RANGE + "&page=-1", RANGE + "&size=51", RANGE + "&size=0",
                RANGE + "&purpose=BAD", RANGE + "&provider=MOCK", RANGE + "&executionId=0",
                RANGE + "&articleId=9223372036854775808", RANGE + "&groupBy=foo", RANGE + "&extra=PRIVATE",
                RANGE + "&model=a&model=b", RANGE + "&model=a%20b")) {
            assertEquals("INVALID_PARAMETER", send(API + query, admin, null, 400).path("code").asString());
        }
    }

    @Test
    void splitsDaysCostsAndPreDispatchStops() throws Exception {
        var days = read("&provider=GMS&size=1");
        var total = days.path("summary");
        assertEquals(4, total.path("attempts").asInt());
        assertEquals(2, total.path("failed").asInt());
        assertEquals(1, total.path("retries").asInt());
        assertEquals(1, total.path("blocked").asInt());
        assertEquals(1, total.path("beforeDispatchFailures").asInt());
        assertEquals(20, total.path("totalTokens").asInt());
        assertEquals(2, total.path("images").asInt());
        assertEquals(2, total.path("unknownCount").asInt());
        assertEquals("0", total.at("/costs/CREDIT").asString());
        assertEquals("0.00125", total.at("/costs/USD").asString());
        assertEquals("2026-12-10", days.at("/items/0/key").asString());
        assertEquals(2, days.at("/items/0/totals/attempts").asInt());
        assertTrue(days.path("hasNext").asBoolean());
        assertEquals(total, read("&page=1&size=1").path("summary"));
        var denied = read("&executionId=" + blocked);
        assertEquals("CREDIT_UNVERIFIED", denied.at("/execution/blockedReason").asString());
        assertEquals(0, denied.at("/summary/attempts").asInt());
        assertEquals(0, denied.at("/summary/unknownCount").asInt());
        assertEquals(1, denied.at("/execution/storyboard/remaining").asInt());
    }

    @Test
    void distinguishesPendingAndConfirmedNonDelivery() throws Exception {
        var earlier = send(API + "?from=2026-12-08&to=2026-12-08&executionId=90", admin, null, 200);
        assertTrue(earlier.at("/execution/calls/0/confirmedNotSent").asBoolean());
        assertEquals(1, earlier.at("/summary/attempts").asInt());
        assertEquals(0, earlier.at("/summary/retries").asInt());
        var empty = read("&executionId=80000");
        assertEquals(0, empty.path("totalElements").asInt());
        assertTrue(empty.path("execution").isNull());
        attempt(99, id(), "GMS", null, "12T03:00:00", "PENDING", null, null);
        var pending = send(API + "?from=2026-12-12&to=2026-12-12&executionId=99", admin, null, 200);
        assertEquals(1, pending.at("/summary/pending").asInt());
        assertEquals(0, pending.at("/summary/failed").asInt());
        assertEquals("REVIEW_REQUIRED", pending.at("/execution/blockedReason").asString());
    }

    @Test
    void keepsLimitsAcrossFiltersAndPages() throws Exception {
        var all = read("&executionId=91&groupBy=EXECUTION");
        var run = all.path("execution");
        assertEquals(1, run.at("/storyboard/used").asInt());
        assertEquals(0, run.at("/storyboard/remaining").asInt());
        assertEquals(2, run.at("/images/used").asInt());
        assertEquals(2, run.at("/images/remaining").asInt());
        assertEquals(2, run.at("/calls/2/cutNo").asInt());
        assertEquals("INVALID_RESPONSE", run.path("blockedReason").asString());
        assertEquals(run, read("&executionId=91&groupBy=MODEL&purpose=IMAGE&model=img-1&size=1&page=12")
                .path("execution"));
        assertEquals(run, read("&executionId=91&purpose=CHAT").path("execution"));
        assertEquals(3, read("&articleId=9007199254740993&groupBy=PURPOSE").at("/summary/attempts").asInt());
        var unsaved = read("&provider=GLOBAL_VOICES&groupBy=ARTICLE");
        assertEquals("UNSAVED", unsaved.at("/items/0/key").asString());
        assertEquals(1, unsaved.at("/items/0/totals/failed").asInt());
        assertEquals("REVIEW_REQUIRED", read("&groupBy=EXECUTION").at("/items/0/execution/blockedReason").asString());
        assertEquals(0, read("&model=missing").path("totalElements").asInt());
        var recorded = app.getBean(AiUsageMapper.class).summarizeGeneration(REQUEST);
        assertEquals(recorded.stream().filter(s -> s.batchExecutionId() == 91)
                .mapToLong(AiUsageMapper.ExecutionSummary::attempts).sum(), all.at("/summary/attempts").asLong());
    }
}
