package io.newstoon.auth;

import io.newstoon.NewsToonApplication;
import io.newstoon.persistence.UserMapper;
import org.junit.jupiter.api.*;
import org.springframework.boot.Banner;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AuthApiTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String EMAIL = "reader@example.org";
    private static final String PASSWORD = " 시연용 암호#11 ";
    private static final String SIGNUP = "/api/auth/signup";
    private static final String LOGIN = "/api/auth/login";
    private static final String ME = "/api/auth/me";
    private static final String ADMIN = "/api/admin/verify";
    private ConfigurableApplicationContext app;
    private HttpClient http;
    private URI base;
    private UserMapper users;
    private JdbcTemplate db;

    @BeforeAll
    void open() {
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        app = new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).bannerMode(Banner.Mode.OFF)
                .properties("logging.level.root=WARN", "spring.config.location=classpath:/,classpath:/config/")
                .run("--server.port=0");
        base = URI.create("http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port"));
        users = app.getBean(UserMapper.class);
        db = app.getBean(JdbcTemplate.class);
        http = HttpClient.newHttpClient();
    }

    @AfterAll
    void close() {
        if (http != null) http.close();
        if (app != null) app.close();
    }

    @BeforeEach
    void clearUsers() {
        db.update("DELETE FROM users");
    }

    @Test
    void signupLoginAndMeReturnOnlyPublicFieldsWithoutSession() throws Exception {
        var reader = signup();
        assertEquals(6, reader.size());
        assertTrue(reader.path("ageGroup").isNull());
        var account = users.findByEmail(EMAIL).orElseThrow();
        assertEquals(Long.toString(account.userId()), reader.path("userId").asString());
        assertEquals(EMAIL, reader.path("email").asString());
        assertEquals("독자", reader.path("nickname").asString());
        assertEquals("USER", reader.path("role").asString());
        assertTrue(reader.path("preferredStyleKey").isNull());
        assertTrue(new BCryptPasswordEncoder().matches(PASSWORD, account.passwordHash()));

        var result = post(LOGIN, Map.of("email", EMAIL, "password", PASSWORD), 200);
        assertEquals(reader, result.get("user"));
        assertEquals("Bearer", result.path("tokenType").asString());
        assertEquals(1800, result.path("expiresIn").asInt());
        var token = result.path("accessToken").asString();
        assertEquals(3, token.split("\\.").length);
        assertEquals(reader, get(ME, token, 200));
        db.update("UPDATE users SET nickname = '새독자' WHERE email = ?", EMAIL);
        assertEquals("새독자", get(ME, token, 200).path("nickname").asString());
        assertCode("AUTH_REQUIRED", get(ME, null, 401));
        assertCode("INVALID_CREDENTIALS", post(LOGIN, Map.of("email", EMAIL, "password", PASSWORD.strip()), 401));
    }

    @Test
    void ageGroupCanBeSelectedChangedAndClearedWithoutRenewingTheToken() throws Exception {
        var original = signup();
        var token = login();
        for (String group : List.of("10s", "20s", "30s", "40s", "50p", "50p")) {
            var updated = patchAge(token, JSON.writeValueAsString(Map.of("ageGroup", group)), 200);
            assertEquals(group, updated.get("ageGroup").asString());
            assertEquals(original.get("userId"), updated.get("userId"));
            assertEquals(updated, get(ME, token, 200));
        }
        var loggedIn = post(LOGIN, Map.of("email", EMAIL, "password", PASSWORD), 200);
        assertEquals("50p", loggedIn.at("/user/ageGroup").asString());
        assertEquals(original, patchAge(token, "{\"ageGroup\":null}", 200));
        assertEquals(original, patchAge(token, "{\"ageGroup\":null}", 200));
        assertEquals(original, get(ME, loggedIn.get("accessToken").asString(), 200));
        assertNull(users.findByEmail(EMAIL).orElseThrow().ageGroup());
    }

    @Test
    void malformedSelectionCannotEraseThePreviousAnswer() throws Exception {
        signup();
        var token = login();
        var saved = patchAge(token, "{\"ageGroup\":\"20s\"}", 200);
        for (String body : List.of("{}", "[]", "null", "{", " ", "{\"ageGroup\":20}",
                "{\"ageGroup\":true}", "{\"ageGroup\":[]}", "{\"ageGroup\":\"\"}",
                "{\"ageGroup\":\"20S\"}", "{\"ageGroup\":\" 20s\"}", "{\"ageGroup\":\"50s\"}",
                "{\"ageGroup\":\"20s\",\"ageGroup\":null}", "{\"ageGroup\":null} {}",
                "{\"role\":\"ADMIN\",\"ageGroup\":null}", "{\"ageGroup\":null,\"userId\":\"1\"}")) {
            assertCode("INVALID_PARAMETER", patchAge(token, body, 400));
        }
        assertEquals(saved, get(ME, token, 200));
    }

    @Test
    void selectionBelongsOnlyToTheActiveAuthenticatedAccount() throws Exception {
        signup();
        var token = login();
        String other = "other@example.org";
        var otherUser = post(SIGNUP, Map.of("email", other, "password", PASSWORD, "nickname", "다른독자"), 201);
        String otherToken = post(LOGIN, Map.of("email", other, "password", PASSWORD), 200)
                .get("accessToken").asString();
        String value = "{\"ageGroup\":\"30s\"}";
        assertCode("AUTH_REQUIRED", patchAge(null, value, 401));
        assertCode("INVALID_TOKEN", patchAge("invalid", value, 401));
        assertNull(users.findByEmail(EMAIL).orElseThrow().ageGroup());
        patchAge(token, value, 200);
        assertEquals(otherUser, get(ME, otherToken, 200));
        db.update("UPDATE users SET status = 'SUSPENDED', auth_version = auth_version + 1 WHERE email = ?", EMAIL);
        assertCode("INVALID_TOKEN", patchAge(token, "{\"ageGroup\":null}", 401));
        assertEquals("30s", users.findByEmail(EMAIL).orElseThrow().ageGroup());
    }

    @Test
    void duplicateSignupKeepsOriginalPasswordAndRole() throws Exception {
        signup();
        var first = users.findByEmail(EMAIL);
        var duplicate = post(SIGNUP, Map.of("email", EMAIL, "nickname", "다른독자", "password", "another-test"), 409);
        assertCode("DUPLICATE_EMAIL", duplicate);
        assertEquals("email", duplicate.path("field").asString());
        assertEquals(first, users.findByEmail(EMAIL));
    }

    @Test
    void concurrentSignupCreatesExactlyOneReader() throws Exception {
        var json = JSON.writeValueAsString(Map.of("email", EMAIL, "nickname", "독자", "password", PASSWORD));
        var request = HttpRequest.newBuilder(base.resolve(SIGNUP)).timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json)).build();
        var first = http.sendAsync(request, HttpResponse.BodyHandlers.discarding());
        var second = http.sendAsync(request, HttpResponse.BodyHandlers.discarding());
        var statuses = List.of(first.get().statusCode(), second.get().statusCode());
        assertEquals(List.of(201, 409), statuses.stream().sorted().toList());
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM users", Integer.class));
    }

    @Test
    void cannotChooseRoleOrSendInvalidInputs() throws Exception {
        var normal = JSON.createObjectNode().put("email", EMAIL).put("nickname", "독자").put("password", PASSWORD);
        for (var field : List.of("role", "status", "password", "nickname", "email")) {
            var body = normal.deepCopy().put(field, field.equals("role") ? "ADMIN" : "x");
            var error = post(SIGNUP, body, 400);
            assertCode("INVALID_PARAMETER", error);
            assertEquals(field, error.path("field").asString());
        }
        assertCode("INVALID_PARAMETER", post(SIGNUP, normal.deepCopy().put("password", 12345678), 400));
        assertCode("INVALID_PARAMETER", post(SIGNUP, normal.deepCopy().put("password", "가".repeat(25)), 400));
        assertCode("INVALID_PARAMETER", send(SIGNUP, "{", null, 400));
        assertTrue(users.findByEmail(EMAIL).isEmpty());
        post(SIGNUP, normal.deepCopy().put("password", "가".repeat(24)), 201);
        post(LOGIN, Map.of("email", EMAIL, "password", "가".repeat(24)), 200);
        assertCode("INVALID_PARAMETER", post(LOGIN, Map.of("email", EMAIL, "password", "가".repeat(25)), 400));
    }

    @Test
    void wrongPasswordAndUnknownEmailHaveSameResponse() throws Exception {
        signup();
        var wrong = post(LOGIN, Map.of("email", EMAIL, "password", "wrong"), 401);
        assertCode("INVALID_CREDENTIALS", wrong);
        assertEquals(wrong, post(LOGIN, Map.of("email", "missing@example.org", "password", PASSWORD), 401));
        assertFalse(wrong.toString().contains(EMAIL));
    }

    @Test
    void rejectsExpiredTamperedAndUnrelatedTokens() throws Exception {
        signup();
        var token = login();
        var account = users.findByEmail(EMAIL).orElseThrow();
        var profile = account.profile();
        var expired = app.getBean(AccessTokens.class).issue(profile, account.authVersion(),
                Instant.now().minus(AccessTokens.LIFETIME).minusSeconds(1));
        assertCode("TOKEN_EXPIRED", get(ME, expired, 401));
        int pos = token.lastIndexOf('.') + 1;
        var changed = token.substring(0, pos) + (token.charAt(pos) == 'a' ? 'b' : 'a') + token.substring(pos + 1);
        for (String invalid : List.of(changed, "invalid", new AccessTokens(users).issue(profile, account.authVersion(), Instant.now()))) {
            var error = get(ME, invalid, 401);
            assertCode("INVALID_TOKEN", error);
            assertFalse(error.toString().contains(invalid));
        }
    }

    @Test
    void adminAndBatchPathsRequireCurrentAdminRole() throws Exception {
        signup();
        var member = login();
        assertCode("AUTH_REQUIRED", get(ADMIN, null, 401));
        assertCode("ACCESS_DENIED", get(ADMIN, member, 403));
        assertCode("ACCESS_DENIED", send("/api/batch/run", "{}", member, 403));
        assertCode("ACCESS_DENIED", send("/api/admin/batch/run", "{}", member, 403));
        db.update("UPDATE users SET role = 'ADMIN' WHERE email = ?", EMAIL);
        assertCode("INVALID_TOKEN", get(ADMIN, member, 401));
        var admin = login();
        var allowed = get(ADMIN, admin, 200);
        assertEquals(EMAIL, allowed.path("adminEmail").asString());
        assertTrue(allowed.path("authenticated").asBoolean());
        assertEquals("ADMIN", get(ME, admin, 200).path("role").asString());
        db.update("UPDATE users SET role = 'USER' WHERE email = ?", EMAIL);
        assertCode("INVALID_TOKEN", get(ADMIN, admin, 401));
        assertCode("ACCESS_DENIED", get(ADMIN, login(), 403));
    }

    @Test
    void deletedAccountLosesAccessAndGuestCanStillReadFeed() throws Exception {
        signup();
        var token = login();
        clearUsers();
        assertCode("INVALID_TOKEN", get(ME, token, 401));
        assertTrue(get("/api/toons", null, 200).path("items").isEmpty());
        assertCode("AUTH_REQUIRED", send("/api/toons/1/like", "{}", null, 401));
    }

    @Test
    void ownerCanEditProfileRotatePasswordAndWithdraw() throws Exception {
        String profile = "/api/users/me/profile", password = "/api/users/me/password", account = "/api/users/me/account";
        signup();
        var token = login();
        get(profile, null, 401);
        assertTrue(get(profile, token, 200).path("noticePushOptIn").asBoolean());
        String update = JSON.writeValueAsString(Map.of("name", "홍길동", "nickname", "새독자", "phone", "010-0000-0000",
                "gender", "UNSPECIFIED", "bio", "테스트", "preferredCategories", List.of("IT", "GLOBAL"),
                "noticePushOptIn", false, "marketingEmailOptIn", true));
        send("PATCH", profile, update.replace("GLOBAL", "ADMIN"), token, 400);
        send("PATCH", profile, update.replace("phone", "userId"), token, 400);
        var changed = send("PATCH", profile, update, token, 200);
        assertEquals(changed, get(profile, token, 200));
        assertEquals("IT", changed.get("preferredCategories").get(0).asString());
        assertEquals("새독자", get(ME, token, 200).get("nickname").asString());
        assertFalse(get(ME, token, 200).has("phone"));
        send("DELETE", account, "{\"password\":\"incorrect\"}", token, 400);
        var next = " 새 비밀번호 2026 ";
        send(password, JSON.writeValueAsString(Map.of("currentPassword", PASSWORD, "newPassword", next)), token, 200);
        get(profile, token, 401);
        post(LOGIN, Map.of("email", EMAIL, "password", PASSWORD), 401);
        var fresh = post(LOGIN, Map.of("email", EMAIL, "password", next), 200).get("accessToken").asString();
        send("DELETE", account, JSON.writeValueAsString(Map.of("password", next)), fresh, 200);
        get(profile, fresh, 401);
        assertTrue(users.findByEmail(EMAIL).isEmpty());
    }

    private JsonNode signup() throws Exception {
        return post(SIGNUP, Map.of("email", " Reader@Example.ORG ", "nickname", " 독자 ", "password", PASSWORD), 201);
    }

    private String login() throws Exception {
        return post(LOGIN, Map.of("email", EMAIL, "password", PASSWORD), 200).get("accessToken").asString();
    }

    private static void assertCode(String code, JsonNode result) {
        assertEquals(code, result.path("code").asString());
        assertTrue(result.has("message") && result.has("field"));
    }

    private JsonNode post(String path, Object body, int status) throws Exception {
        return send(path, JSON.writeValueAsString(body), null, status);
    }

    private JsonNode get(String path, String bearer, int status) throws Exception {
        return send(path, null, bearer, status);
    }

    private JsonNode patchAge(String bearer, String body, int status) throws Exception {
        return send("PATCH", ME + "/age-group", body, bearer, status);
    }

    private JsonNode send(String path, String body, String bearer, int status) throws Exception {
        return send(body == null ? "GET" : "POST", path, body, bearer, status);
    }

    private JsonNode send(String method, String path, String body, String bearer, int status) throws Exception {
        var request = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(10));
        if (body != null) {
            request.header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body));
        }
        if (bearer != null) request.header("Authorization", "Bearer " + bearer);
        var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), path);
        assertTrue(response.headers().firstValue("Set-Cookie").isEmpty());
        assertFalse(response.body().contains(PASSWORD));
        assertFalse(response.body().contains("passwordHash"));
        assertFalse(response.body().contains("$2a$"));
        return JSON.readTree(response.body());
    }
}
