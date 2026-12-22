package io.newstoon.seed;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static io.newstoon.seed.SeedExample.JSON;
import static org.junit.jupiter.api.Assertions.*;

class ViewEventApiTest extends InteractionApiFixture {
    private static final String SESSION = "abcd0000-0000-4000-8000-000000000001";
    private static final String START = "2026-12-09T23:59:56.123456789+09:00";
    private static final String END = "2026-12-10T00:00:10+09:00";

    @BeforeEach
    void clear() {
        db.update("DELETE FROM view_event");
        db.update("DELETE FROM view_session");
    }

    private String path(String id) {
        return TOONS + id + "/view-events";
    }

    private String event(String type, String time) {
        return """
                {"viewSessionId":"%s","eventType":"%s","occurredAt":"%s"}""".formatted(SESSION, type, time);
    }

    private int count() {
        return db.queryForObject("SELECT COUNT(*) FROM view_event", Integer.class);
    }

    @Test
    void replaysTheStatisticsSampleThroughHttp() throws Exception {
        var tokens = new HashMap<String, String>();
        try (var input = getClass().getResourceAsStream("/contracts/statistics/sample.json")) {
            var sessions = JSON.readTree(Objects.requireNonNull(input)).get("sessions");
            int sent = 0;
            for (var session : sessions) {
                String member = session.path("authenticatedAs").asString(null);
                if (member != null && !tokens.containsKey(member)) tokens.put(member, register("sample" + member));
                for (var item : session.get("events")) {
                    String id = switch (item.get("toonId").asString()) {
                        case "102" -> policy;
                        case "101" -> global;
                        default -> throw new AssertionError("표본의 기사 ID를 확인해 주세요.");
                    };
                    String body = JSON.writeValueAsString(Map.of("viewSessionId", session.get("viewSessionId"),
                            "eventType", item.get("eventType"), "occurredAt", item.get("occurredAt")));
                    send(path(id), tokens.get(member), body, 204);
                    sent++;
                }
            }
            assertEquals(35, sent);
        }
        assertEquals(15, db.queryForObject("SELECT COUNT(*) FROM view_session", Integer.class));
        assertEquals(11, db.queryForObject("SELECT COUNT(DISTINCT user_id) FROM view_session", Integer.class));
        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM view_session WHERE user_id IS NULL", Integer.class));
        assertEquals(33, count());
        assertEquals(3, db.queryForObject("""
                SELECT COUNT(*) FROM view_event JOIN view_session USING (view_session_id)
                WHERE user_id IS NULL
                """, Integer.class));
        assertEquals(22, db.queryForObject("SELECT COUNT(*) FROM view_event WHERE event_type='START'", Integer.class));
        assertEquals(8, db.queryForObject(
                "SELECT COUNT(*) FROM view_event WHERE toon_id=? AND event_type='FINISH'", Integer.class, Long.parseLong(policy)));
        assertEquals(0, db.queryForObject("SELECT SUM(view_count) FROM newstoon", Integer.class));
    }

    @Test
    void retryPreservesOriginalTimestampsAndAuthenticatedOwner() throws Exception {
        String reader = send("/api/auth/me", first, null, 200).get("userId").asString();
        var before = Instant.now().minusSeconds(1);
        var response = http.send(request(path(policy), first).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(event("START", START))).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(204, response.statusCode());
        assertEquals("", response.body());
        var stored = db.queryForMap("SELECT * FROM view_event");
        var occurred = db.queryForObject("SELECT occurred_at FROM view_event", OffsetDateTime.class);
        var remainder = (Number) stored.getOrDefault("sub_micro_nanos", 0);
        assertEquals(OffsetDateTime.parse(START).toInstant(), occurred.plusNanos(remainder.intValue()).toInstant());
        var received = db.queryForObject("SELECT received_at FROM view_event", OffsetDateTime.class).toInstant();
        assertTrue(received.isAfter(before) && received.isBefore(Instant.now().plusSeconds(1)));
        send(path(policy), first, event("START", END).replace("abcd", "ABCD"), 204);
        assertEquals(stored, db.queryForMap("SELECT * FROM view_event"));
        assertEquals(reader, db.queryForObject("SELECT user_id FROM view_session", String.class));
        assertThrows(DuplicateKeyException.class, () -> db.update("INSERT INTO view_event SELECT * FROM view_event"));
    }

    @Test
    void checksOrderPerArticleByInstantAndAllowsDelayedDelivery() throws Exception {
        String finish = event("FINISH", END);
        send(path(policy), null, finish, 409);
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM view_session", Integer.class));
        send(path(policy), null, event("START", START), 204);
        send(path(global), null, finish, 409);
        send(path(policy), null, event("FINISH", "2026-12-09T14:59:56.123456788Z"), 409);
        assertEquals(1, count());
        send(path(policy), null, finish, 204);
        send(path(policy), null, finish, 204);
        send(path(global), null, event("START", START), 204);
        send(path(global), null, event("FINISH", "2026-12-09T14:59:56.123456789Z"), 204);
        assertEquals(4, count());
        assertNull(db.queryForObject("SELECT user_id FROM view_session", Long.class));
    }

    @Test
    void ownerCannotChangeAcrossArticlesOrWhenSigningInOrOut() throws Exception {
        String start = event("START", START);
        send(path(policy), first, start, 204);
        send(path(policy), second, start, 409);
        send(path(global), second, start, 409);
        assertEquals("VIEW_SESSION_CONFLICT",
                send(path(global), second, event("FINISH", END), 409).get("code").asString());
        send(path(policy), null, event("FINISH", END), 409);
        send(path(global), null, start.replace("abcd", "dcba"), 204);
        send(path(global), first, start.replace("abcd", "dcba"), 409);
        assertEquals(2, count());
    }

    @Test
    void rejectsInvalidAuthorizationHiddenToonsAndMalformedInput() throws Exception {
        String start = event("START", START);
        String path = path(policy);
        send(path, "invalid", start, 401);
        var unsupported = request(path, null).header("Authorization", "Basic abc")
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(start));
        assertEquals(401, http.send(unsupported.build(), HttpResponse.BodyHandlers.discarding()).statusCode());
        String suspended = register("suspended");
        db.update("UPDATE users SET status='SUSPENDED' WHERE email='suspended@example.org'");
        send(path, suspended, start, 401);
        for (String id : List.of("0", "01", "-1", "abc", "9223372036854775808")) {
            send(path(id), null, start, 400);
        }
        send(path("1"), null, start, 404);
        db.update("UPDATE newstoon SET generation_source='LOCAL' WHERE toon_id=?", Long.parseLong(policy));
        try {
            send(path, first, start, 404);
        } finally {
            db.update("UPDATE newstoon SET generation_source='PREGENERATED' WHERE toon_id=?", Long.parseLong(policy));
        }
        send(path + "?userId=1", first, start, 400);
        for (String invalid : List.of("", "{", "null", "[]", "{}", start + " {}",
                start.replace(SESSION, "0-0-4000-8000-1"), start.replace("-4000-", "-1000-"),
                start.replace("-8000-", "-7000-"), start.replace("viewSessionId", "session"),
                start.replace("\"START\"", "0"), event("start", START), event("END", END),
                event("START", "2026-12-09T23:59:56"), event("START", "2026-02-30T10:00:00Z"),
                start.replace("}", ",\"eventType\":\"START\"}"),
                start.replace("}", ",\"userId\":\"1\"}"), start.replace("}", ",\"ageGroup\":\"10s\"}"),
                start.replace("}", ",\"receivedAt\":\"" + END + "\"}"))) {
            assertEquals("INVALID_PARAMETER", send(path, first, invalid, 400).get("code").asString());
        }
        assertEquals(0, count());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM view_session", Integer.class));
    }

    @Test
    void concurrentRetriesAcceptBothArticlesButOnlyOneOwner() throws Exception {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (boolean sameOwner : List.of(true, false)) {
                clear();
                var start = new CyclicBarrier(8);
                var calls = new ArrayList<Future<Integer>>();
                for (int i = 0; i < start.getParties(); i++) {
                    String token = i % 2 == 0 || sameOwner ? first : second;
                    String path = path(i % 2 == 0 ? policy : global);
                    calls.add(pool.submit(() -> {
                        var req = request(path, token).header("Content-Type", "application/json")
                                .POST(HttpRequest.BodyPublishers.ofString(event("START", START))).build();
                        start.await(10, TimeUnit.SECONDS);
                        return http.send(req, HttpResponse.BodyHandlers.discarding()).statusCode();
                    }));
                }
                int accepted = 0;
                for (var call : calls) {
                    int status = call.get(25, TimeUnit.SECONDS);
                    if (status == 204) accepted++;
                    else assertEquals(409, status);
                }
                assertEquals(sameOwner ? 8 : 4, accepted);
                assertEquals(sameOwner ? 2 : 1, count());
                assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM view_session", Integer.class));
            }
        }
    }
}
