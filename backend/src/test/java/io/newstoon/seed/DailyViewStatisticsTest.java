package io.newstoon.seed;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static io.newstoon.seed.SeedExample.JSON;
import static org.junit.jupiter.api.Assertions.*;

class DailyViewStatisticsTest extends InteractionApiFixture {
    private static final String RUN = "/api/batch/statistics";
    private static final String HISTORY = "/api/admin/batch/executions";
    private static final String DAY = "2026-12-09";
    private static final String NEXT = "2026-12-10";
    private String admin;

    @BeforeAll
    void operator() throws Exception {
        register("operator");
        db.update("UPDATE users SET role = 'ADMIN' WHERE email = 'operator@example.org'");
        admin = send("/api/auth/login", null,
                """
                {"email":"operator@example.org","password":"local-test-only"}
                """, 200).get("accessToken").asString();
    }

    @BeforeEach
    void clear() {
        db.update("DELETE FROM daily_view_statistics");
        db.update("DELETE FROM view_event");
        db.update("DELETE FROM view_session");
    }

    @Test
    void countsByKoreanStartDayEvenWhenTheFinishArrivesLater() throws Exception {
        String late = null;
        int sent = 0;
        try (var input = getClass().getResourceAsStream("/contracts/statistics/sample.json")) {
            for (var session : JSON.readTree(Objects.requireNonNull(input)).get("sessions")) {
                // 회원별 고유 인원 대신 세션·기사 쌍을 집계하므로 로그인 세션은 한 회원으로 재현한다.
                String reader = session.hasNonNull("authenticatedAs") ? first : null;
                for (var event : session.get("events")) {
                    String toon = event.get("toonId").asString().equals("102") ? policy : global;
                    String body = JSON.writeValueAsString(Map.of("viewSessionId", session.get("viewSessionId"),
                            "eventType", event.get("eventType"), "occurredAt", event.get("occurredAt")));
                    if (event.path("receivedAt").asString("").startsWith("2026-12-10T09:00")) {
                        late = body;
                    } else {
                        send(TOONS + toon + "/view-events", reader, body, 204);
                        sent++;
                    }
                }
            }
        }
        assertEquals(33, sent);
        var before = aggregate(DAY, 17, 8, 2);
        aggregate(NEXT, 5, 2, 2);
        for (int i = 0; i < 2; i++) send(TOONS + policy + "/view-events", first, Objects.requireNonNull(late), 204);
        var after = aggregate(DAY, 17, 9, 2);
        assertNotEquals(before.get("executionId"), after.get("executionId"));
        assertEquals(before, send(HISTORY + "/" + before.get("executionId").asString(), admin, null, 200));
        assertEquals(after, send(HISTORY + "?jobName=dailyViewStatisticsJob&size=1", admin, null, 200).at("/items/0"));
        aggregate(DAY, 17, 9, 2);
        assertEquals(4, db.queryForObject("SELECT COUNT(*) FROM daily_view_statistics", Integer.class));
        checkRow(DAY, policy, "POLICY_BRIEFING", "POLICY", 12, 6);
        checkRow(DAY, global, "GLOBAL_VOICES", "GLOBAL", 5, 3);
        checkRow(NEXT, policy, "POLICY_BRIEFING", "POLICY", 3, 2);
        checkRow(NEXT, global, "GLOBAL_VOICES", "GLOBAL", 2, 0);
        db.update("DELETE FROM view_event");
        aggregate(DAY, 0, 0, 0);
        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM daily_view_statistics", Integer.class));
        checkRow(NEXT, policy, "POLICY_BRIEFING", "POLICY", 3, 2);
    }

    @Test
    void blocksOverlappingGenerationAndAggregation() throws Exception {
        var jobs = app.getBean(JobRepository.class);
        var params = new JobParametersBuilder()
                .addLocalDate("date", LocalDate.parse(DAY)).toJobParameters();
        var instance = jobs.createJobInstance("dailyViewStatisticsJob", params);
        var active = jobs.createJobExecution(instance, params, new ExecutionContext());
        try {
            for (var response : List.of(send(RUN, admin, body(NEXT), 409),
                    send("/api/batch/run", admin, "{\"provider\":\"GLOBAL_VOICES\"}", 409))) {
                assertEquals("ALREADY_RUNNING", response.get("code").asString());
                assertEquals(Long.toString(active.getId()), response.get("executionId").asString());
            }
        } finally {
            active.setStatus(BatchStatus.STOPPED);
            jobs.update(active);
        }
    }

    @Test
    void leavesPreviousTotalsIntactWhenReplacementFails() throws Exception {
        String session = UUID.randomUUID().toString();
        String start = JSON.writeValueAsString(Map.of("viewSessionId", session, "eventType", "START",
                "occurredAt", "2026-12-09T14:59:59.999999999Z"));
        String path = TOONS + policy + "/view-events";
        send(path, null, start, 204);
        aggregate(DAY, 1, 0, 1);
        send(path, null, start.replace("START", "FINISH").replace("14:59:59.999999999", "15:00:00"), 204);
        db.execute("ALTER TABLE daily_view_statistics ADD CONSTRAINT test_failure CHECK (finishes = 0)");
        try {
            var failed = await(send(RUN, admin, body(DAY), 202));
            assertEquals("FAILED", failed.get("status").asString());
            assertTrue(failed.at("/statistics/starts").isNull());
            assertFalse(failed.toString().contains("test_failure"));
            checkRow(DAY, policy, "POLICY_BRIEFING", "POLICY", 1, 0);
        } finally {
            db.execute("ALTER TABLE daily_view_statistics DROP CONSTRAINT test_failure");
        }
        aggregate(DAY, 1, 1, 1);
    }

    @Test
    void limitsExecutionToAdministratorsAndValidatesDates() throws Exception {
        send(RUN, null, body(DAY), 401);
        send(RUN, first, body(DAY), 403);
        for (String input : List.of("{}", body("2026-02-29"), body("2026-2-01"), body("0000-01-01"),
                "{\"date\":null}", "{\"date\":\"2026-12-09\",\"mode\":\"GMS\"}",
                "{\"date\":\"2026-12-09\",\"date\":\"2026-12-10\"}")) {
            send(RUN, admin, input, 400);
        }
        var key = UUID.randomUUID().toString();
        var receipt = keyed(DAY, key, 202);
        assertEquals(receipt, keyed(DAY, key, 202));
        assertEquals("KEY_CONFLICT", keyed(NEXT, key, 409).get("code").asString());
        var done = await(receipt);
        assertEquals("COMPLETED", done.get("status").asString());
        String path = HISTORY + "/" + receipt.get("executionId").asString();
        send(path, first, null, 403);
        send(path, null, null, 401);
        send("/api/batch/executions/" + receipt.get("executionId").asString() + "/retry", admin, "{}", 409);
    }

    private String body(String date) {
        return "{\"date\":\"" + date + "\"}";
    }

    private JsonNode keyed(String date, String key, int status) throws Exception {
        var request = request(RUN, admin).header("Content-Type", "application/json").header("Idempotency-Key", key)
                .POST(HttpRequest.BodyPublishers.ofString(body(date))).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode());
        return JSON.readTree(response.body());
    }

    private JsonNode await(JsonNode receipt) throws Exception {
        var path = HISTORY + "/" + receipt.get("executionId").asString();
        for (int i = 0; i < 200; i++) {
            var row = send(path, admin, null, 200);
            if (!row.path("endedAt").isNull()) return row;
            Thread.sleep(50);
        }
        return fail("배치가 끝나지 않았습니다.");
    }

    private JsonNode aggregate(String date, long starts, long finishes, int rows) throws Exception {
        var row = await(send(RUN, admin, body(date), 202));
        assertEquals("COMPLETED", row.get("status").asString(), row::toString);
        assertEquals("dailyViewStatisticsJob", row.get("jobName").asString());
        assertTrue(row.get("generation").isNull());
        assertEquals(date, row.at("/statistics/date").asString());
        assertEquals(starts, row.at("/statistics/starts").asLong());
        assertEquals(finishes, row.at("/statistics/finishes").asLong());
        assertEquals("aggregateViews", row.at("/steps/0/name").asString());
        assertEquals(rows, row.at("/steps/0/writeCount").asInt());
        assertFalse(row.toString().contains("viewSessionId"));
        return row;
    }

    private void checkRow(String date, String toon, String provider, String category, int starts, int finishes) {
        assertEquals(1, db.queryForObject("""
                SELECT COUNT(*) FROM daily_view_statistics
                 WHERE start_date = ? AND toon_id = ? AND source_provider = ? AND category = ?
                   AND starts = ? AND finishes = ?
                """, Integer.class, LocalDate.parse(date), Long.parseLong(toon), provider, category, starts, finishes));
    }
}
