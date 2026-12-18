package io.newstoon.seed;

import io.newstoon.NewsToonApplication;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.Banner;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static io.newstoon.seed.SeedExample.JSON;
import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReactionApiTest {
    private static final String SAVED = "/api/users/me/bookmarks";
    private static final String TOONS = "/api/toons/";
    private ConfigurableApplicationContext app;
    private JdbcTemplate db;
    private HttpClient http;
    private URI base;
    private Path uploads;
    private String policy;
    private String global;
    private String first;
    private String second;

    @BeforeAll
    void start(@TempDir Path temp) throws Exception {
        uploads = temp.resolve("uploads");
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        app = new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).bannerMode(Banner.Mode.OFF)
                .properties("logging.level.root=WARN", "spring.config.location=classpath:/,classpath:/config/")
                .run("--server.port=0", "--NEWSTOON_UPLOAD_ROOT=" + uploads);
        db = app.getBean(JdbcTemplate.class);
        base = URI.create("http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port"));
        http = HttpClient.newHttpClient();

        db.execute("ALTER TABLE newstoon ALTER COLUMN toon_id RESTART WITH 9007199254740993");
        var seed = temp.resolve("seed");
        SeedExample.policy(seed, "1");
        SeedExample.global(seed);
        var report = app.getBean(SeedImporter.class).run(seed);
        assertEquals(2, report.count(SeedImporter.Status.IMPORTED), report::summary);
        policy = db.queryForObject("SELECT toon_id FROM newstoon WHERE category='POLICY'", String.class);
        global = db.queryForObject("SELECT toon_id FROM newstoon WHERE category='GLOBAL'", String.class);
        first = register("first");
        second = register("second");
    }

    @BeforeEach
    void clear() {
        db.update("DELETE FROM user_like");
        db.update("DELETE FROM user_bookmark");
    }

    @AfterAll
    void stop() {
        if (http != null) http.close();
        if (app != null) app.close();
    }

    private String register(String name) throws Exception {
        String body = JSON.writeValueAsString(Map.of("email", name + "@example.org",
                "password", "local-only-29", "nickname", name));
        send("/api/auth/signup", null, body, 201);
        return send("/api/auth/login", null, body, 200).get("accessToken").asString();
    }

    private JsonNode send(String path, String token, String body, int expected) throws Exception {
        var request = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(20));
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null) {
            request.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        }
        var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, response.statusCode(), path);
        return JSON.readTree(response.body());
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
            db.update("UPDATE newstoon SET generation_source = 'LOCAL' WHERE toon_id = ?", policy);
            send(TOONS + policy + "/like", first, "", 404);
            assertEquals(0, send(SAVED, first, null, 200).get("totalElements").asInt());
        } finally {
            Files.write(last, image);
            db.update("UPDATE newstoon SET generation_source = 'PREGENERATED' WHERE toon_id = ?", policy);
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
