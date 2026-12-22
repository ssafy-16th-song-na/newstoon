package io.newstoon.seed;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static io.newstoon.seed.SeedExample.JSON;
import static org.junit.jupiter.api.Assertions.*;

class CommentApiTest extends InteractionApiFixture {
    private static final String DELETE = "/api/comments/";

    @BeforeAll
    void largeIds() {
        db.execute("ALTER TABLE toon_comment ALTER COLUMN comment_id RESTART WITH 9007199254740993");
    }

    @BeforeEach
    void clear() {
        db.update("DELETE FROM toon_comment");
    }

    private String path(String toonId) {
        return TOONS + toonId + "/comments";
    }

    private String body(String content) {
        return JSON.writeValueAsString(Map.of("content", content));
    }

    private JsonNode post(String toonId, String token, String content) throws Exception {
        return send(path(toonId), token, body(content), 201);
    }

    private HttpResponse<String> delete(String id, String token) throws Exception {
        return http.send(request(DELETE + id, token).DELETE().build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void readsPubliclyAndPersonalizesOnlyTheOwnershipFlag() throws Exception {
        var empty = send(path(policy), null, null, 200);
        assertTrue(empty.get("items").isEmpty());
        assertEquals(20, empty.get("size").asInt());
        assertEquals(0, empty.get("totalElements").asInt());

        var created = post(policy, first, "　 좋은  기사네요! 🌿\u00a0");
        assertEquals(Set.of("id", "toonId", "author", "content", "createdAt", "isMine"), created.propertyNames());
        assertTrue(created.get("id").isString());
        assertTrue(Long.parseLong(created.get("id").asString()) > 9007199254740992L);
        assertEquals(policy, created.get("toonId").asString());
        assertEquals("first", created.get("author").asString());
        assertEquals("좋은  기사네요! 🌿", created.get("content").asString());
        assertTrue(created.get("isMine").asBoolean());
        assertFalse(created.get("createdAt").asString().isBlank());

        assertEquals(created, send(path(policy), first, null, 200).at("/items/0"));
        var guest = send(path(policy) + "?userId=1", null, null, 200).at("/items/0");
        assertFalse(guest.get("isMine").asBoolean());
        assertEquals(created.get("id"), guest.get("id"));
        assertEquals(guest, send(path(policy), second, null, 200).at("/items/0"));
        assertTrue(send(path(global), null, null, 200).get("items").isEmpty());
        assertEquals(0, db.queryForObject("SELECT SUM(view_count) FROM newstoon", Integer.class));
    }

    @Test
    void validatesOneLineByUnicodeCodePointAndRequiresOnlyContent() throws Exception {
        var url = path(policy);
        for (String text : List.of("", "   ", "\u00a0　", "\u200b\ufeff", "\t", "a\tb", "a\nb", "a\r",
                "\u2028안녕", "앞\u2029뒤", "끝\0", "가".repeat(301), "😀".repeat(301))) {
            var error = send(url, first, body(text), 400);
            assertEquals("INVALID_PARAMETER", error.get("code").asString());
            assertEquals("content", error.get("field").asString());
        }
        for (String json : List.of("", "{", "null", "[]", "{}", "{\"content\":5}", "{\"content\":null}",
                "{\"content\":\"ok\",\"userId\":\"2\"}", "{\"content\":\"ok\",\"author\":\"other\"}",
                "{\"content\":\"a\",\"content\":\"b\"}", "{\"content\":\"a\"}{}", "{\"content\":\"\\uD800\"}")) {
            assertEquals("INVALID_PARAMETER", send(url, first, json, 400).get("code").asString());
        }
        assertEquals(0, send(url, null, null, 200).get("totalElements").asInt());
        for (String text : List.of("가", "가".repeat(300), "😀".repeat(300), "올해의 '뉴스' <한 줄>")) {
            assertEquals(text, post(policy, first, " " + text + " ").get("content").asString());
        }
    }

    @Test
    void requiresAnActiveMemberAndOnlyDeletesTheAuthorsOwnComment() throws Exception {
        String url = path(global);
        assertEquals("AUTH_REQUIRED", send(url, null, body("글"), 401).get("code").asString());
        assertEquals("INVALID_TOKEN", send(url, "invalid", null, 401).get("code").asString());
        String id = post(global, first, "제 댓글입니다").get("id").asString();

        assertEquals(401, delete(id, null).statusCode());
        var other = delete(id + "?userId=1", second);
        assertEquals(403, other.statusCode());
        assertEquals("ACCESS_DENIED", JSON.readTree(other.body()).get("code").asString());
        String suspended = register("suspended");
        db.update("UPDATE users SET status = 'SUSPENDED' WHERE email = 'suspended@example.org'");
        assertEquals("INVALID_TOKEN", send(url, suspended, body("글"), 401).get("code").asString());
        assertEquals(401, delete(id, suspended).statusCode());
        assertEquals("제 댓글입니다", send(url, null, null, 200).at("/items/0/content").asString());

        var deleted = delete(id, first);
        assertEquals(204, deleted.statusCode());
        assertEquals("", deleted.body());
        assertTrue(send(url, null, null, 200).get("items").isEmpty());
        var repeated = delete(id, first);
        assertEquals(404, repeated.statusCode());
        assertEquals("COMMENT_NOT_FOUND", JSON.readTree(repeated.body()).get("code").asString());
    }

    @Test
    void pagesNewestFirstAndRejectsInvalidParameters() throws Exception {
        String url = path(policy);
        var older = post(policy, first, "먼저 쓴 댓글");
        var newer = post(policy, second, "나중에 쓴 댓글");
        post(global, second, "다른 기사");
        var latest = send(url + "?size=1", second, null, 200);
        assertEquals(2, latest.get("totalElements").asInt());
        assertTrue(latest.get("hasNext").asBoolean());
        assertEquals(newer, latest.at("/items/0"));
        var next = send(url + "?page=1&size=1", first, null, 200);
        assertEquals(older, next.at("/items/0"));
        assertFalse(next.get("hasNext").asBoolean());
        assertTrue(send(url + "?page=2147483647&size=50", null, null, 200).get("items").isEmpty());
        for (String query : List.of("?page=-1", "?page=2147483648", "?size=0", "?size=51", "?size=1&size=2")) {
            assertEquals("INVALID_PARAMETER", send(url + query, null, null, 400).get("code").asString());
        }
        for (String id : List.of("0", "-1", "01", "abc", "9223372036854775808")) {
            assertEquals("toonId", send(path(id), null, null, 400).get("field").asString());
            assertEquals("toonId", send(path(id), first, body("글"), 400).get("field").asString());
            var error = delete(id, first);
            assertEquals(400, error.statusCode());
            assertEquals("commentId", JSON.readTree(error.body()).get("field").asString());
        }
    }

    @Test
    void missingAndUnpublishedToonsCannotBeReadOrCommentedOn() throws Exception {
        String id = post(global, first, "공개 시점에 작성").get("id").asString();
        String thumbnail = send(TOONS + global, null, null, 200).get("thumbnailUrl").asString();
        var last = uploads.resolve(thumbnail.substring(1)).resolveSibling("04.jpg");
        byte[] image = Files.readAllBytes(last);
        try {
            Files.delete(last);
            db.update("UPDATE newstoon SET generation_source='LOCAL' WHERE toon_id = ?", Long.parseLong(policy));
            for (String toon : List.of("1", policy, global)) {
                assertEquals("TOON_NOT_FOUND", send(path(toon), null, null, 404).get("code").asString());
                assertEquals("TOON_NOT_FOUND", send(path(toon), first, body("글"), 404).get("code").asString());
            }
            assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM toon_comment", Integer.class));
            assertEquals(204, delete(id, first).statusCode());
        } finally {
            Files.write(last, image);
            db.update("UPDATE newstoon SET generation_source='PREGENERATED' WHERE toon_id = ?", Long.parseLong(policy));
        }
    }

    @Test
    void simultaneousWritersReceiveTheirOwnInsertedRow() throws Exception {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var start = new CyclicBarrier(2);
            var left = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return post(global, first, "첫 독자의 글");
            });
            var right = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return post(global, second, "두 번째 독자의 글");
            });
            var a = left.get(25, TimeUnit.SECONDS);
            var b = right.get(25, TimeUnit.SECONDS);
            assertNotEquals(a.get("id"), b.get("id"));
            assertEquals("first", a.get("author").asString());
            assertEquals("첫 독자의 글", a.get("content").asString());
            assertEquals("second", b.get("author").asString());
            assertEquals("두 번째 독자의 글", b.get("content").asString());
            assertEquals(2, send(path(global), null, null, 200).get("totalElements").asInt());
        }
    }

    @Test
    void concurrentOwnerDeletesOnlyRemoveOneRow() throws Exception {
        String id = post(policy, first, "한 번만 삭제").get("id").asString();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var start = new CyclicBarrier(2);
            Callable<Integer> remove = () -> {
                start.await(10, TimeUnit.SECONDS);
                return delete(id, first).statusCode();
            };
            var left = pool.submit(remove);
            var right = pool.submit(remove);
            var results = List.of(left.get(25, TimeUnit.SECONDS), right.get(25, TimeUnit.SECONDS));
            assertEquals(List.of(204, 404), results.stream().sorted().toList());
        }
    }
}
