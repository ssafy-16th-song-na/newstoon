package io.newstoon.seed;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static io.newstoon.seed.SeedExample.JSON;
import static org.junit.jupiter.api.Assertions.*;

class StatisticsApiTest extends InteractionApiFixture {
    private static final String API = "/api/admin/statistics";
    private static final String DAY = "2026-12-09";
    private static final String NEXT = "2026-12-10";
    private static final String RANGE = "?from=" + DAY + "&to=" + NEXT;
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
        db.update("DELETE FROM daily_view_refresh");
        db.update("DELETE FROM daily_view_statistics");
        db.update("DELETE FROM view_event");
        db.update("DELETE FROM view_session");
    }

    @Test
    void matchesAllReferencePeriodsAndCountsEachMemberOncePerArticle() throws Exception {
        var input = fixture("sample");
        var tokens = new HashMap<String, String>();
        for (String member : input.get("profiles").propertyNames()) {
            String token = register("sample" + member);
            tokens.put(member, token);
            age(token, input.get("profiles").get(member).toString());
        }
        for (var session : input.get("sessions")) {
            String token = tokens.get(session.path("authenticatedAs").asString(null));
            for (var event : session.get("events")) {
                String id = event.get("toonId").asString().equals("102") ? policy : global;
                String body = JSON.writeValueAsString(Map.of("viewSessionId", session.get("viewSessionId"),
                        "eventType", event.get("eventType"), "occurredAt", event.get("occurredAt")));
                send(TOONS + id + "/view-events", token, body, 204);
            }
        }
        aggregate(DAY);
        aggregate(NEXT);
        aggregate("2026-12-11");
        var expected = fixture("expected");
        assertEquals(11, expected.size());
        for (var row : expected) {
            String id = row.path("toonId").asString(null);
            String path = id == null ? API : detail(id.equals("102") ? policy : global);
            var result = read(path + "?from=" + row.get("from").asString() + "&to=" + row.get("to").asString());
            var totals = result.at("/trend/totals");
            assertEquals(row.get("starts").asLong(), totals.get("starts").asLong());
            assertEquals(row.get("finishes").asLong(), totals.get("finishes").asLong());
            if (row.get("ratePercent").isNull()) assertTrue(totals.get("ratePercent").isNull());
            else assertEquals(row.get("ratePercent").asDouble(), totals.get("ratePercent").asDouble());
            if (id != null) assertEquals(row.get("display"), result.get("display"));
        }

        var overview = read(API + RANGE + "&size=1");
        assertEquals(2, overview.get("totalElements").asInt());
        assertTrue(overview.get("hasNext").asBoolean());
        assertTrue(overview.at("/items/0/article/toonId").isString());
        assertEquals(policy, overview.at("/items/0/article/toonId").asString());
        assertEquals(53.33, overview.at("/items/0/metrics/ratePercent").asDouble());
        assertEquals(global, read(API + RANGE + "&size=1&page=1").at("/items/0/article/toonId").asString());
        assertEquals(0, read(API + RANGE + "&page=2147483647").path("items").size());
        assertEquals(DAY, overview.at("/trend/days/0/date").asString());
        assertEquals(17, overview.at("/trend/days/0/metrics/starts").asInt());
        assertEquals(5, overview.at("/trend/days/1/metrics/starts").asInt());
        assertFalse(overview.has("display"));
        var domestic = read(API + RANGE + "&provider=POLICY_BRIEFING&category=POLICY");
        assertEquals(15, domestic.at("/trend/totals/starts").asInt());
        assertEquals(1, domestic.path("items").size());
        var overseas = read(API + RANGE + "&provider=GLOBAL_VOICES");
        assertEquals(7, overseas.at("/trend/totals/starts").asInt());
        var none = read(API + RANGE + "&category=GLOBAL&provider=POLICY_BRIEFING");
        assertEquals(0, none.path("items").size());
        assertTrue(none.at("/trend/totals/ratePercent").isNull());
        assertEquals(2, none.at("/trend/days").size());
        assertEquals("EMPTY", read(detail(policy) + RANGE + "&category=GLOBAL").at("/display/status").asString());

        // 기간 중 세 번 시작한 m1의 현재 선택을 한 번만 제외한다.
        age(tokens.get("m1"), "null");
        assertEquals(5, read(detail(policy) + RANGE).at("/display/counts/1").asInt());
        age(tokens.get("m1"), "\"30s\"");
        var changed = read(detail(policy) + RANGE);
        assertEquals("[null,5,5,null,null]", changed.at("/display/counts").toString());
        assertEquals(15, changed.at("/trend/totals/starts").asInt());
    }

    @Test
    void masksOneSmallBandAndWaitsForLateStartsBeforeReleasingShares() throws Exception {
        for (var band : List.of("10s", "20s", "30s", "40s", "50p")) {
            for (int i = 0; i < (band.equals("50p") ? 4 : 5); i++) start(band, i);
        }
        String path = detail(policy) + RANGE;
        var empty = read(path);
        assertEquals("EMPTY", empty.at("/display/status").asString());
        assertTrue(empty.at("/trend/lastAggregatedAt").isNull());
        aggregate(NEXT);
        var zero = read(path);
        assertEquals(1, zero.at("/trend/days").size());
        assertTrue(zero.at("/trend/lastAggregatedAt").isString());
        assertEquals(0, zero.at("/trend/days/0/metrics/starts").asInt());
        aggregate(DAY);
        var partial = read(path);
        assertEquals("PARTIAL", partial.at("/display/status").asString());
        assertEquals("[5,5,5,5,null]", partial.at("/display/counts").toString());
        assertTrue(partial.at("/display/respondents").isNull());
        assertTrue(partial.at("/display/shares").isNull());
        start("50p", 4);
        assertEquals(partial, read(path));
        aggregate(DAY);
        var visible = read(path);
        assertEquals("VISIBLE", visible.at("/display/status").asString());
        assertEquals(25, visible.at("/display/respondents").asInt());
        assertEquals("[5,5,5,5,5]", visible.at("/display/counts").toString());
        assertEquals(5, visible.at("/display/shares").size());
        for (var share : visible.at("/display/shares")) assertEquals(20.0, share.asDouble());
        assertEquals(visible.at("/trend/days/0/aggregatedAt"), visible.at("/trend/lastAggregatedAt"));
    }

    @Test
    void preservesLegacyTotalsWithoutGuessingWhichMembersWereIncluded() throws Exception {
        db.update("""
                INSERT INTO daily_view_statistics (start_date, source_provider, category, toon_id, starts, finishes)
                SELECT DATE '2026-12-09', a.source_provider, n.category, n.toon_id, 2, 1
                  FROM newstoon n JOIN article a ON a.article_id = n.article_id
                """);
        var report = read(API + RANGE);
        assertEquals(4, report.at("/trend/totals/starts").asInt());
        assertEquals(2, report.get("totalElements").asInt());
        assertEquals(Long.toString(Math.min(Long.parseLong(policy), Long.parseLong(global))),
                report.at("/items/0/article/toonId").asString());
        var legacy = read(detail(policy) + RANGE);
        assertEquals(1, legacy.at("/trend/totals/finishes").asInt());
        assertTrue(legacy.get("display").isNull());
        assertEquals(DAY, legacy.at("/reaggregationDates/0").asString());
        aggregate(DAY);
        var fresh = read(detail(policy) + RANGE);
        assertEquals(0, fresh.get("reaggregationDates").size());
        assertEquals("EMPTY", fresh.at("/display/status").asString());
    }

    @Test
    void rejectsNonAdminsAndInvalidFilters() throws Exception {
        for (var path : List.of(API, detail(policy))) {
            send(path + RANGE, null, null, 401);
            send(path + RANGE, first, null, 403);
            for (String suffix : List.of("", "?from=" + DAY, "?from=" + NEXT + "&to=" + DAY,
                    "?from=2026-02-29&to=" + DAY, RANGE + "&from=" + DAY, RANGE + "&provider=UNKNOWN",
                    RANGE + "&category=OTHER", RANGE + "&ageGroup=10s", RANGE + "&userId=1")) {
                assertEquals("INVALID_PARAMETER", send(path + suffix, admin, null, 400).path("code").asString());
            }
        }
        for (String suffix : List.of("&page=-1", "&size=0", "&size=51", "&page=1&page=2")) {
            send(API + RANGE + suffix, admin, null, 400);
        }
        for (String id : List.of("01", "-1", "0", "9223372036854775808")) {
            send(detail(id) + RANGE, admin, null, 400);
        }
        send(detail(policy) + RANGE + "&page=0", admin, null, 400);
        assertEquals("TOON_NOT_FOUND", send(detail("1") + RANGE, admin, null, 404).get("code").asString());
    }

    private String detail(String id) {
        return API + "/toons/" + id;
    }

    private JsonNode read(String path) throws Exception {
        var result = send(path, admin, null, 200);
        for (String key : List.of("userId", "viewSessionId", "email", "nickname", "uniqueMembers", "rawCounts",
                "nonRespondents", "responseRate")) {
            assertFalse(result.toString().contains("\"" + key + "\""), key);
        }
        return result;
    }

    private void age(String token, String json) throws Exception {
        var patch = request("/api/auth/me/age-group", token).header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"ageGroup\":" + json + "}")).build();
        assertEquals(200, http.send(patch, HttpResponse.BodyHandlers.discarding()).statusCode());
    }

    private void start(String age, int index) {
        String email = age + index + "@example.org";
        db.update("INSERT INTO users(email, nickname, password_hash, age_group) VALUES (?, ?, 'fixture', ?)",
                email, age + index, age);
        String session = UUID.randomUUID().toString();
        db.update("INSERT INTO view_session SELECT ?, user_id FROM users WHERE email = ?", session, email);
        db.update("""
                INSERT INTO view_event(view_session_id, toon_id, event_type, occurred_at)
                VALUES (?, ?, 'START', TIMESTAMP WITH TIME ZONE '2026-12-08 15:00:00+00')
                """, session, Long.parseLong(policy));
    }

    private void aggregate(String date) throws Exception {
        var run = send("/api/batch/statistics", admin, "{\"date\":\"" + date + "\"}", 202);
        String path = "/api/admin/batch/executions/" + run.get("executionId").asString();
        for (int attempt = 0; attempt < 200; attempt++) {
            var status = send(path, admin, null, 200);
            if (!status.path("endedAt").isNull()) {
                assertEquals("COMPLETED", status.get("status").asString());
                return;
            }
            Thread.sleep(50);
        }
        fail("시청 집계 대기 시간 초과");
    }

    private JsonNode fixture(String file) throws Exception {
        try (var input = getClass().getResourceAsStream("/contracts/statistics/" + file + ".json")) {
            return JSON.readTree(Objects.requireNonNull(input));
        }
    }
}
