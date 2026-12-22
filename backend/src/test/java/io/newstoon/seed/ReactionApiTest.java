package io.newstoon.seed;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import tools.jackson.databind.JsonNode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static io.newstoon.seed.SeedExample.JSON;
import static org.junit.jupiter.api.Assertions.*;

class ReactionApiTest extends InteractionApiFixture {
    private static final String SAVED = "/api/users/me/bookmarks";

    @BeforeEach
    void clear() {
        db.update("DELETE FROM toon_vote");
        db.update("DELETE FROM user_like");
        db.update("DELETE FROM user_bookmark");
    }

    @Test
    void votesArePerReaderReplaceableAndOnlyForPublishedStories() throws Exception {
        String path = TOONS + policy + "/poll";
        String a = "{\"choice\":\"A\"}", b = "{\"choice\":\"B\"}";
        assertEquals(0, send(path, null, null, 200).get("optionACount").asLong());
        send(path, null, a, 401);
        send(path, first, "{\"choice\":\"C\"}", 400);
        send(path, first, "{\"choice\":\"A\",\"userId\":2}", 400);
        send(TOONS + "9999999/poll", first, a, 404);
        assertEquals(send(path, first, a, 200), send(path, first, a, 200));
        assertEquals(1, send(path, second, b, 200).get("optionACount").asInt());
        var result = send(path, first, b, 200);
        assertEquals(0, result.get("optionACount").asInt());
        assertEquals(2, result.get("optionBCount").asInt());
        assertEquals("B", send(path, first, null, 200).get("choice").asString());
        assertTrue(send(path, null, null, 200).path("choice").isNull());
    }

    private JsonNode toggle(String id, String action, String token) throws Exception {
        return send(TOONS + id + "/" + action, token, "", 200);
    }

    private JsonNode state(String id, String token) throws Exception {
        return send(TOONS + id + "/reactions", token, null, 200);
    }

    private void assertState(JsonNode response, boolean liked, boolean bookmarked, int count) {
        assertEquals(JSON.valueToTree(Map.of("toonId", policy, "liked", liked,
                "bookmarked", bookmarked, "likesCount", count)), response);
    }

    @Test
    void togglesIndependentlyAndCountsAllReadersWithoutChangingOtherReaders() throws Exception {
        assertState(state(policy, first), false, false, 0);
        assertState(toggle(policy, "like", first), true, false, 1);
        assertState(toggle(policy, "bookmark", first), true, true, 1);
        assertState(state(policy, second), false, false, 1);
        assertState(toggle(policy, "like", second), true, false, 2);
        assertState(state(policy, first), true, true, 2);
        assertState(toggle(policy, "like", first), false, true, 1);
        assertState(toggle(policy, "bookmark", first), false, false, 1);
        assertState(state(policy, second), true, false, 1);
        assertTrue(send(SAVED, first, null, 200).get("items").isEmpty());
        assertEquals(0, db.queryForObject("SELECT SUM(view_count) FROM newstoon", Integer.class));
    }

    @Test
    void listsOnlyMyBookmarksInSaveOrderWithFeedPagingAndSources() throws Exception {
        toggle(policy, "bookmark", first);
        toggle(global, "bookmark", first);
        assertTrue(send(SAVED + "?userId=1", second, null, 200).get("items").isEmpty());
        toggle(policy, "bookmark", second);

        var latest = send(SAVED + "?size=1", first, null, 200);
        assertEquals(2, latest.get("totalElements").asInt());
        assertTrue(latest.get("hasNext").asBoolean());
        assertEquals(send(TOONS + "?category=GLOBAL", null, null, 200).at("/items/0"), latest.at("/items/0"));
        var next = send(SAVED + "?page=1&size=1", first, null, 200);
        assertEquals(policy, next.at("/items/0/id").asString());
        assertFalse(next.get("hasNext").asBoolean());
        assertEquals(1, send(SAVED + "?category=DOMESTIC", first, null, 200).get("totalElements").asInt());
        assertTrue(send(SAVED + "?page=2147483647", first, null, 200).get("items").isEmpty());
        for (String query : List.of("?page=-1", "?size=51", "?size=1&size=1", "?category=global")) {
            assertEquals("INVALID_PARAMETER", send(SAVED + query, first, null, 400).get("code").asString());
        }

        toggle(policy, "bookmark", first);
        assertEquals(1, send(SAVED, first, null, 200).get("totalElements").asInt());
        assertEquals(policy, send(SAVED, second, null, 200).at("/items/0/id").asString());
        toggle(policy, "bookmark", first);
        assertEquals(policy, send(SAVED, first, null, 200).at("/items/0/id").asString());
    }

    @Test
    void usesOnlyTheAuthenticatedReaderAndRejectsGuestsAndSuspendedAccounts() throws Exception {
        for (String action : List.of("like", "bookmark", "reactions")) {
            String path = TOONS + policy + "/" + action;
            String body = action.equals("reactions") ? null : "";
            assertEquals("AUTH_REQUIRED", send(path, null, body, 401).get("code").asString());
        }
        assertEquals("AUTH_REQUIRED", send(SAVED, null, null, 401).get("code").asString());
        assertEquals("INVALID_TOKEN", send(SAVED, "invalid", null, 401).get("code").asString());

        String other = send("/api/auth/me", second, null, 200).get("userId").asString();
        String forged = JSON.writeValueAsString(Map.of("userId", other, "toonId", global));
        assertState(send(TOONS + policy + "/bookmark?userId=" + other, first, forged, 200), false, true, 0);
        assertState(state(policy, second), false, false, 0);
        assertEquals(policy, send(SAVED, first, null, 200).at("/items/0/id").asString());

        String suspended = register("suspended");
        db.update("UPDATE users SET status='SUSPENDED' WHERE email='suspended@example.org'");
        assertEquals("INVALID_TOKEN", send(TOONS + policy + "/like", suspended, "", 401).get("code").asString());
        assertEquals("INVALID_TOKEN", send(SAVED, suspended, null, 401).get("code").asString());
    }

    @Test
    void rejectsInvalidAndHiddenToonsAndFiltersMissingPanelsBeforePaging() throws Exception {
        for (String action : List.of("like", "bookmark", "reactions")) {
            String body = action.equals("reactions") ? null : "";
            for (String id : List.of("0", "01", "-1", "abc", "9223372036854775808")) {
                assertEquals("toonId", send(TOONS + id + "/" + action, first, body, 400).get("field").asString());
            }
            assertEquals("TOON_NOT_FOUND", send(TOONS + "1/" + action, first, body, 404).get("code").asString());
        }
        toggle(policy, "bookmark", first);
        toggle(global, "bookmark", first);
        String thumbnail = send(TOONS + global, null, null, 200).get("thumbnailUrl").asString();
        Path last = uploads.resolve(thumbnail.substring(1)).resolveSibling("04.jpg");
        byte[] image = Files.readAllBytes(last);
        try {
            Files.delete(last);
            send(TOONS + global + "/like", first, "", 404);
            send(TOONS + global + "/bookmark", first, "", 404);
            send(TOONS + global + "/reactions", first, null, 404);
            var page = send(SAVED + "?size=1", first, null, 200);
            assertEquals(policy, page.at("/items/0/id").asString());
            assertEquals(1, page.get("totalElements").asInt());
            assertFalse(page.get("hasNext").asBoolean());
            db.update("UPDATE newstoon SET generation_source = 'LOCAL' WHERE toon_id = ?", Long.parseLong(policy));
            send(TOONS + policy + "/like", first, "", 404);
            assertEquals(0, send(SAVED, first, null, 200).get("totalElements").asInt());
        } finally {
            Files.write(last, image);
            db.update("UPDATE newstoon SET generation_source = 'PREGENERATED' WHERE toon_id = ?", Long.parseLong(policy));
        }
        assertEquals(2, send(SAVED, first, null, 200).get("totalElements").asInt());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM user_like", Integer.class));
    }

    @Test
    void serializesConcurrentTogglesEvenWhenThereWasNoReaction() throws Exception {
        // 같은 회원과 작품으로 동시에 시작한다. 홀수 번이면 한 행, 한 번 더 누르면 0행이다.
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (String action : List.of("like", "bookmark")) {
                String field = action.equals("like") ? "liked" : "bookmarked";
                var start = new CyclicBarrier(9);
                var calls = new ArrayList<Future<JsonNode>>();
                for (int i = 0; i < start.getParties(); i++) {
                    calls.add(pool.submit(() -> {
                        start.await(10, TimeUnit.SECONDS);
                        return toggle(policy, action, first);
                    }));
                }
                int added = 0;
                for (var call : calls) {
                    var result = call.get(25, TimeUnit.SECONDS);
                    if (result.get(field).asBoolean()) added++;
                    assertEquals(result.get("liked").asBoolean() ? 1 : 0, result.get("likesCount").asInt());
                }
                assertEquals(5, added);
                assertTrue(state(policy, first).get(field).asBoolean());
                String count = action.equals("like") ? "SELECT COUNT(*) FROM user_like"
                        : "SELECT COUNT(*) FROM user_bookmark";
                assertEquals(1, db.queryForObject(count, Integer.class));
                assertState(toggle(policy, action, first), false, false, 0);
                assertEquals(0, db.queryForObject(count, Integer.class));
            }
        }
    }

    @Test
    void databaseAlsoRejectsDuplicatePairs() throws Exception {
        toggle(policy, "like", first);
        toggle(policy, "bookmark", first);
        assertThrows(DuplicateKeyException.class, () -> db.update(
                "INSERT INTO user_like (user_id, toon_id) SELECT user_id, toon_id FROM user_like"));
        assertThrows(DuplicateKeyException.class, () -> db.update(
                "INSERT INTO user_bookmark (user_id, toon_id) SELECT user_id, toon_id FROM user_bookmark"));
    }

    @Test
    void rollsBackIfReadingTheResultFails() throws Exception {
        db.execute("ALTER TABLE user_like RENAME TO offline_like");
        try {
            var error = send(TOONS + policy + "/bookmark", first, "", 500);
            assertEquals("INTERNAL_ERROR", error.get("code").asString());
            assertFalse(error.toString().contains("user_like"));
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM user_bookmark", Integer.class));
        } finally {
            db.execute("ALTER TABLE offline_like RENAME TO user_like");
        }
    }
}
