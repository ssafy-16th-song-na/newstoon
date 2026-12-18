package io.newstoon.admin;

import io.newstoon.NewsToonApplication;
import org.junit.jupiter.api.*;
import org.springframework.boot.Banner;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MemberApiTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String API = "/api/admin/members";
    private static final String ME = "/api/auth/me";
    private static final String LOGIN = "/api/auth/login";
    private static final String PASSWORD = "test-password-18";
    private static final String READER = "reader_18@example.org";
    private static final String ADMIN = "operator@example.org";
    private static final String SUSPEND = "{\"status\":\"SUSPENDED\"}";
    private static final String RESTORE = "{\"status\":\"ACTIVE\"}";
    private ConfigurableApplicationContext app;
    private JdbcTemplate db;
    private HttpClient http;
    private URI base;
    private String adminId;
    private String admin;
    private String readerId;
    private String detail;
    private String status;

    @BeforeAll
    void open() throws Exception {
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        app = new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).bannerMode(Banner.Mode.OFF)
                .properties("logging.level.root=WARN", "spring.config.location=classpath:/,classpath:/config/")
                .run("--server.port=0");
        db = app.getBean(JdbcTemplate.class);
        base = URI.create("http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port"));
        http = HttpClient.newHttpClient();
        adminId = signup(ADMIN, "운영자");
        db.update("UPDATE users SET role = 'ADMIN' WHERE email = ?", ADMIN);
        admin = login(ADMIN);
    }

    @AfterAll
    void close() {
        if (http != null) http.close();
        if (app != null) app.close();
    }

    @BeforeEach
    void prepare() throws Exception {
        db.update("DELETE FROM users WHERE email <> ?", ADMIN);
        readerId = signup(READER, "서울 독자");
        detail = API + "/" + readerId;
        status = detail + "/status";
    }

    @Test
    void allRoutesRequireCurrentAdministrator() throws Exception {
        String reader = login(READER);
        for (var path : List.of(API, detail, status)) {
            String body = path.equals(status) ? SUSPEND : null;
            assertEquals("AUTH_REQUIRED", send(path, body, null, 401).get("code").asString());
            assertEquals("ACCESS_DENIED", send(path, body, reader, 403).get("code").asString());
        }
        assertEquals(readerId, send(ME, null, reader, 200).get("userId").asString());
        assertEquals(0, version());
    }

    @Test
    void searchFiltersAndPagesUseTheSameRowsAndOnlyReturnMemberFields() throws Exception {
        db.update("UPDATE users SET preferred_style_key = 'EDITORIAL' WHERE email = ?", READER);
        String newer = signup("other@example.org", "서울 100%뉴스");
        var first = get("?size=1");
        assertEquals(3, first.get("totalElements").asInt());
        assertTrue(first.get("hasNext").asBoolean());
        assertEquals(newer, first.at("/items/0/userId").asString());
        var second = get("?size=1&page=1&role=USER&status=ACTIVE");
        assertEquals(2, second.get("totalElements").asInt());
        assertFalse(second.get("hasNext").asBoolean());
        var member = send(detail, null, admin, 200);
        assertEquals(member, second.at("/items/0"));
        assertEquals(Set.of("userId", "nickname", "email", "role", "status", "createdAt", "preferredStyleKey"),
                Set.copyOf(member.propertyNames()));
        assertEquals(readerId, member.get("userId").asString());
        assertEquals("EDITORIAL", member.get("preferredStyleKey").asString());
        assertEquals("ACTIVE", member.get("status").asString());
        assertEquals(member, get("?q=%20READER_18%40ExAmPle%20").at("/items/0"));
        assertEquals(2, get("?q=" + URLEncoder.encode("서울", UTF_8)).get("totalElements").asInt());
        assertEquals(1, get("?q=_").get("totalElements").asInt());
        assertEquals(1, get("?q=%25").get("totalElements").asInt());
        assertEquals(adminId, get("?role=ADMIN").at("/items/0/userId").asString());
        assertEquals(3, get("?role=ALL&status=ALL").get("totalElements").asInt());
        assertTrue(get("?q=nobody").get("items").isEmpty());
        assertTrue(get("?page=2147483647&size=50").get("items").isEmpty());
    }

    @Test
    void suspensionRejectsExistingTokenAndLoginUntilExplicitRestore() throws Exception {
        String previous = login(READER);
        var original = send(ME, null, previous, 200);
        var suspended = send(status, SUSPEND, admin, 200);
        assertEquals("SUSPENDED", suspended.get("status").asString());
        assertEquals(suspended, send(detail, null, admin, 200));
        assertEquals(suspended, get("?status=SUSPENDED&role=USER&q=reader").at("/items/0"));
        assertEquals(0, get("?status=ACTIVE&role=USER").get("totalElements").asInt());
        assertEquals("INVALID_TOKEN", send(ME, null, previous, 401).get("code").asString());
        assertEquals("INVALID_TOKEN", send(API, null, previous, 401).get("code").asString());
        assertEquals("ACCOUNT_SUSPENDED", send(LOGIN, credentials(READER, PASSWORD), null, 403).get("code").asString());
        assertEquals("INVALID_CREDENTIALS", send(LOGIN, credentials(READER, "wrong"), null, 401).get("code").asString());
        assertTrue(send("/api/toons", null, null, 200).has("items"));
        assertEquals(1, version());

        assertEquals("ACTIVE", send(status, RESTORE, admin, 200).get("status").asString());
        assertEquals("INVALID_TOKEN", send(ME, null, previous, 401).get("code").asString());
        String fresh = login(READER);
        assertNotEquals(previous, fresh);
        assertEquals(original, send(ME, null, fresh, 200));
        send(status, RESTORE, admin, 200);
        assertEquals(2, version());
        assertEquals(original, send(ME, null, fresh, 200));
    }

    @Test
    void simultaneousSuspensionsInvalidateExactlyOnce() throws Exception {
        var request = request(status, SUSPEND, admin);
        var first = http.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        var second = http.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        for (var result : List.of(first.get(), second.get())) {
            assertEquals(200, result.statusCode());
            assertEquals("SUSPENDED", JSON.readTree(result.body()).get("status").asString());
        }
        assertEquals(1, version());
    }

    @Test
    void administratorsCannotSuspendThemselvesOrEachOther() throws Exception {
        db.update("UPDATE users SET role = 'ADMIN' WHERE email = ?", READER);
        for (String id : List.of(adminId, readerId)) {
            var response = send(API + "/" + id + "/status", SUSPEND, admin, 409);
            assertEquals("ADMIN_PROTECTED", response.get("code").asString());
        }
        assertEquals(2, get("?role=ADMIN&status=ACTIVE").get("totalElements").asInt());
    }

    @Test
    void rejectsBadFiltersIdsAndBodiesWithoutChangingTheAccount() throws Exception {
        for (String filter : List.of("?status=DORMANT", "?role=OWNER", "?page=-1", "?size=0", "?size=51",
                "?page=2147483648", "?q=" + "a".repeat(255), "?role=USER&role=ADMIN", "?extra=1")) {
            assertEquals("INVALID_PARAMETER", send(API + filter, null, admin, 400).get("code").asString());
        }
        for (String id : List.of("0", "01", "abc", "9223372036854775808")) {
            send(API + "/" + id, null, admin, 400);
            send(API + "/" + id + "/status", SUSPEND, admin, 400);
        }
        String missing = API + "/" + Long.MAX_VALUE;
        assertEquals("MEMBER_NOT_FOUND", send(missing, null, admin, 404).get("code").asString());
        assertEquals("MEMBER_NOT_FOUND", send(missing + "/status", SUSPEND, admin, 404).get("code").asString());
        for (String body : List.of("", "{", "{}", "null", "[]", "{\"status\":null}", "{\"status\":true}",
                "{\"status\":\"DORMANT\"}", "{\"status\":\"ACTIVE\",\"role\":\"ADMIN\"}",
                "{\"status\":\"ACTIVE\",\"status\":\"SUSPENDED\"}", SUSPEND + " {}")) {
            assertEquals("INVALID_PARAMETER", send(status, body, admin, 400).get("code").asString());
        }
        assertEquals(0, version());
        assertEquals("USER", send(detail, null, admin, 200).get("role").asString());
    }

    private long version() {
        return db.queryForObject("SELECT auth_version FROM users WHERE email = ?", Long.class, READER);
    }

    private JsonNode get(String query) throws Exception {
        return send(API + query, null, admin, 200);
    }

    private String signup(String email, String nickname) throws Exception {
        var body = JSON.writeValueAsString(Map.of("email", email, "password", PASSWORD, "nickname", nickname));
        return send("/api/auth/signup", body, null, 201).get("userId").asString();
    }

    private String credentials(String email, String password) {
        return JSON.writeValueAsString(Map.of("email", email, "password", password));
    }

    private String login(String email) throws Exception {
        return send(LOGIN, credentials(email, PASSWORD), null, 200).get("accessToken").asString();
    }

    private HttpRequest request(String path, String body, String bearer) {
        var request = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(10));
        if (body != null) {
            request.header("Content-Type", "application/json")
                    .method(path.endsWith("/status") ? "PATCH" : "POST", HttpRequest.BodyPublishers.ofString(body));
        }
        if (bearer != null) request.header("Authorization", "Bearer " + bearer);
        return request.build();
    }

    private JsonNode send(String path, String body, String bearer, int expected) throws Exception {
        var response = http.send(request(path, body, bearer), HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, response.statusCode(), path);
        assertFalse(response.body().contains(PASSWORD));
        assertFalse(response.body().contains("passwordHash"));
        assertFalse(response.body().contains("$2a$"));
        assertFalse(response.body().contains("authVersion"));
        return JSON.readTree(response.body());
    }
}
