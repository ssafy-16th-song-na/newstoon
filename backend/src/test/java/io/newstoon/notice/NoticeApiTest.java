package io.newstoon.notice;

import io.newstoon.NewsToonApplication;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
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
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class NoticeApiTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String PUBLIC = "/api/notices";
    private static final String ADMIN = "/api/admin/notices";
    private static final String BASIC = """
            {"title":"  점검 안내  ","content":"  첫째 줄\\n둘째 줄  "}
            """;
    private static final String PUBLISH = "{\"status\":\"PUBLISHED\"}";
    private static final String HIDE = "{\"status\":\"DRAFT\"}";
    private static final String PIN = "{\"isPinned\":true}";
    private static final String EMAIL = "operator@example.org";
    private static final String READER = "reader@example.org";
    @TempDir static Path directory;
    private ConfigurableApplicationContext app;
    private HttpClient http;
    private URI base;
    private String admin;
    private String reader;

    @BeforeAll
    void open() throws Exception {
        startServer();
        for (String email : List.of(EMAIL, READER)) {
            send("POST", "/api/auth/signup", credentials(email), null, 201);
        }
        app.getBean(JdbcTemplate.class).update("UPDATE users SET role = 'ADMIN' WHERE email = ?", EMAIL);
        login();
    }

    private void startServer() {
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        app = new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).bannerMode(Banner.Mode.OFF)
                .properties("logging.level.root=WARN", "spring.config.location=classpath:/,classpath:/config/")
                .run("--server.port=0", "--spring.datasource.url=jdbc:h2:file:" + directory.resolve("notices"));
        http = HttpClient.newHttpClient();
        base = URI.create("http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port"));
    }

    private String credentials(String email) {
        return JSON.writeValueAsString(Map.of("email", email, "password", "test-password-19", "nickname", "독자"));
    }

    private void login() throws Exception {
        admin = send("POST", "/api/auth/login", credentials(EMAIL), null, 200).get("accessToken").asString();
        reader = send("POST", "/api/auth/login", credentials(READER), null, 200).get("accessToken").asString();
    }

    @BeforeEach
    void clear() {
        app.getBean(JdbcTemplate.class).update("DELETE FROM notice");
    }

    @AfterAll
    void close() {
        if (http != null) http.close();
        if (app != null) app.close();
    }

    @Test
    void draftEditPublishHideRepublishAndDelete() throws Exception {
        var draft = send("POST", ADMIN, BASIC, admin, 201);
        assertTrue(draft.get("id").isString());
        String path = "/" + draft.get("id").asString();
        assertEquals("점검 안내", draft.get("title").asString());
        assertEquals("첫째 줄\n둘째 줄", draft.get("content").asString());
        assertEquals("DRAFT", draft.get("status").asString());
        assertEquals("서비스", draft.get("categoryLabel").asString());
        assertEquals("운영팀", draft.get("author").asString());
        assertFalse(draft.get("isPinned").asBoolean());
        assertEquals(draft, get(ADMIN + path, admin));
        assertEquals(0, get(PUBLIC, null).get("totalElements").asInt());
        var missing = send("GET", PUBLIC + "/" + Long.MAX_VALUE, null, null, 404);
        for (var token : List.of(reader, admin)) {
            assertEquals(missing, send("GET", PUBLIC + path, null, token, 404));
        }
        assertEquals(missing, send("GET", PUBLIC + path, null, null, 404));
        var edited = send("PUT", ADMIN + path, """
                {"title":"변경된 공지","content":"점검 시간","category":"MAINTENANCE","categoryLabel":"점검",
                 "author":"공지팀","isPinned":true}
                """, admin, 200);
        assertEquals("DRAFT", edited.get("status").asString());
        assertEquals("점검", edited.get("categoryLabel").asString());
        assertTrue(get(PUBLIC, null).get("items").isEmpty());

        var visible = send("PATCH", ADMIN + path + "/status", PUBLISH, admin, 200);
        assertEquals(visible, get(PUBLIC, null).at("/items/0"));
        send("HEAD", PUBLIC + path, null, null, 200);
        assertEquals(0, get(ADMIN + path, admin).get("views").asInt());
        var viewed = get(PUBLIC + path, null);
        assertEquals("변경된 공지", viewed.get("title").asString());
        assertEquals(1, viewed.get("views").asInt());
        var changed = send("PUT", ADMIN + path, BASIC, admin, 200);
        assertEquals("PUBLISHED", changed.get("status").asString());
        assertTrue(changed.get("isPinned").asBoolean());
        assertEquals("공지팀", changed.get("author").asString());
        assertEquals(draft.get("createdAt"), changed.get("createdAt"));
        assertEquals(changed, get(PUBLIC, reader).at("/items/0"));

        var hidden = send("PATCH", ADMIN + path + "/status", HIDE, admin, 200);
        assertEquals("DRAFT", hidden.get("status").asString());
        assertEquals(0, get(PUBLIC, admin).get("totalElements").asInt());
        assertEquals(missing, send("GET", PUBLIC + path, null, null, 404));
        send("HEAD", PUBLIC + path, null, null, 404);
        assertEquals(hidden, get(ADMIN + path, admin));
        assertEquals(1, hidden.get("views").asInt());
        var stillHidden = send("PUT", ADMIN + path, BASIC, admin, 200);
        assertEquals("DRAFT", stillHidden.get("status").asString());
        assertEquals(missing, send("GET", PUBLIC + path, null, reader, 404));
        send("PATCH", ADMIN + path + "/status", PUBLISH, admin, 200);
        assertEquals(2, get(PUBLIC + path, reader).get("views").asInt());
        send("DELETE", ADMIN + path, null, admin, 204);
        assertEquals(missing, send("GET", PUBLIC + path, null, null, 404));
        assertEquals(missing, send("GET", ADMIN + path, null, admin, 404));
        assertTrue(get(PUBLIC, null).get("items").isEmpty());
    }

    @Test
    void everyManagementOperationRequiresAnAdministrator() throws Exception {
        var draft = send("POST", ADMIN, BASIC, admin, 201);
        String path = ADMIN + "/" + draft.get("id").asString();
        record Action(String method, String url, String body) { }
        for (var action : List.of(new Action("GET", ADMIN, null), new Action("GET", path, null),
                new Action("POST", ADMIN, BASIC), new Action("PUT", path, BASIC),
                new Action("PATCH", path + "/status", PUBLISH), new Action("PATCH", path + "/pin", PIN),
                new Action("DELETE", path, null))) {
            var guest = send(action.method(), action.url(), action.body(), null, 401);
            var member = send(action.method(), action.url(), action.body(), reader, 403);
            assertEquals("AUTH_REQUIRED", guest.get("code").asString());
            assertEquals("ACCESS_DENIED", member.get("code").asString());
        }
        assertEquals(draft, get(path, admin));
        assertEquals(1, get(ADMIN, admin).get("totalElements").asInt());
        assertTrue(get(PUBLIC + "/", null).get("items").isEmpty());
    }

    @Test
    void hiddenRowsNeverAffectHomeSearchCountsOrderingOrPaging() throws Exception {
        var pin = send("POST", ADMIN, """
                {"title":"필독","content":"first 100%","category":"POLICY","status":"PUBLISHED","isPinned":true}
                """, admin, 201);
        var newer = send("POST", ADMIN, """
                {"title":"신규 공지","content":"second","category":"UPDATE","status":"PUBLISHED","author":"서울 운영팀"}
                """, admin, 201);
        var secret = send("POST", ADMIN, """
                {"title":"신규 공지 초안","content":"비공개","category":"UPDATE","isPinned":true}
                """, admin, 201);
        String hiddenId = secret.get("id").asString();
        var first = get(PUBLIC + "?size=1", null);
        assertEquals(2, first.get("totalElements").asInt());
        assertEquals(pin, first.at("/items/0"));
        assertTrue(first.get("hasNext").asBoolean());
        var second = get(PUBLIC + "?size=1&page=1", reader);
        assertEquals(newer, second.at("/items/0"));
        assertFalse(second.get("hasNext").asBoolean());
        assertEquals(1, get(PUBLIC + "?category=UPDATE", null).get("totalElements").asInt());
        assertEquals(1, get(PUBLIC + "?q=FIRST", null).get("totalElements").asInt());
        assertEquals(1, get(PUBLIC + "?q=%25", null).get("totalElements").asInt());
        assertEquals(newer, get(PUBLIC + "?q=" + URLEncoder.encode("서울", UTF_8), null).at("/items/0"));
        assertEquals(0, get(PUBLIC + "?q=" + URLEncoder.encode("비공개", UTF_8), admin).get("totalElements").asInt());
        assertEquals(3, get(ADMIN + "?status=ALL", admin).get("totalElements").asInt());
        assertEquals(secret, get(ADMIN + "?status=DRAFT&category=UPDATE", admin).at("/items/0"));
        assertEquals(2, get(ADMIN + "?status=PUBLISHED", admin).get("totalElements").asInt());
        send("PATCH", ADMIN + "/" + pin.get("id").asString() + "/pin", "{\"isPinned\":false}", admin, 200);
        assertEquals(newer, get(PUBLIC, null).at("/items/0"));
        send("DELETE", ADMIN + "/" + hiddenId, null, admin, 204);
        assertTrue(get(ADMIN + "?status=DRAFT", admin).get("items").isEmpty());
    }

    @Test
    void invalidInputCannotAccidentallyPublishOrChangeExistingContent() throws Exception {
        var draft = send("POST", ADMIN, BASIC, admin, 201);
        String path = ADMIN + "/" + draft.get("id").asString();
        for (String body : List.of("", "{", "{}", "null", "[]", BASIC + " {}", """
                {"title":" ","content":"본문"}
                """, """
                {"title":"제목","content":true}
                """, """
                {"title":"제목","content":"본문","category":"ALL"}
                """, """
                {"title":"제목","content":"본문","category":"UPDATE","categoryLabel":"점검"}
                """, """
                {"title":"제목","content":"본문","status":"DRAFT","status":"PUBLISHED"}
                """, """
                {"title":"제목","content":"본문","isPinned":1}
                """, """
                {"title":"제목","content":"본문","views":1234}
                """, """
                {"title":"제목","content":"본문","status":"HIDDEN"}
                """, JSON.writeValueAsString(Map.of("title", "가".repeat(201), "content", "정상")),
                JSON.writeValueAsString(Map.of("title", "정상", "content", "a".repeat(10001))))) {
            assertEquals("INVALID_PARAMETER", send("POST", ADMIN, body, admin, 400).get("code").asString());
            send("PUT", path, body, admin, 400);
        }
        send("PATCH", path + "/status", "{\"status\":\"PUBLISHED\",\"title\":\"변경\"}", admin, 400);
        send("PATCH", path + "/status", "{\"status\":null}", admin, 400);
        send("PATCH", path + "/pin", "{\"isPinned\":\"true\"}", admin, 400);
        assertEquals(draft, get(path, admin));
        assertEquals(1, get(ADMIN, admin).get("totalElements").asInt());
        assertEquals(0, get(PUBLIC, null).get("totalElements").asInt());
    }

    @Test
    void rejectsInvalidFiltersAndIdsAndUsesNotFoundForMissingRows() throws Exception {
        for (String query : List.of("?page=-1", "?size=51", "?size=0", "?q=a&q=b", "?category=BAD",
                "?status=DRAFT", "?status=PUBLISHED", "?q=" + "a".repeat(201))) {
            send("GET", PUBLIC + query, null, null, 400);
        }
        send("GET", ADMIN + "?status=BAD", null, admin, 400);
        send("GET", ADMIN + "?status=DRAFT&status=PUBLISHED", null, admin, 400);
        for (String value : List.of("0", "-1", "01", "bad", "9223372036854775808")) {
            send("GET", PUBLIC + "/" + value, null, null, 400);
            send("DELETE", ADMIN + "/" + value, null, admin, 400);
        }
        String missing = ADMIN + "/" + Long.MAX_VALUE;
        send("PUT", missing, BASIC, admin, 404);
        send("PATCH", missing + "/status", PUBLISH, admin, 404);
        send("PATCH", missing + "/pin", PIN, admin, 404);
        send("DELETE", missing, null, admin, 404);
    }

    @Test
    void limitsCountCharactersAndPinnedDraftStaysHidden() throws Exception {
        String title = "📣".repeat(200);
        String content = "안내".repeat(5000);
        var draft = send("POST", ADMIN, JSON.writeValueAsString(Map.of("title", title,
                "content", content, "author", "가".repeat(50))), admin, 201);
        String id = draft.get("id").asString();
        var pinned = send("PATCH", ADMIN + "/" + id + "/pin", PIN, admin, 200);
        assertTrue(pinned.get("isPinned").asBoolean());
        assertEquals(title, pinned.get("title").asString());
        assertEquals(content, pinned.get("content").asString());
        assertTrue(get(PUBLIC, null).get("items").isEmpty());
        send("GET", PUBLIC + "/" + id, null, null, 404);
        send("POST", ADMIN, JSON.writeValueAsString(Map.of("title", title, "content", content,
                "author", "가".repeat(51))), admin, 400);
    }

    @Test
    void concurrentViewsCountOnlySuccessfulPublicDetails() throws Exception {
        String id = send("POST", ADMIN, BASIC, admin, 201).get("id").asString();
        send("PATCH", ADMIN + "/" + id + "/status", PUBLISH, admin, 200);
        var request = request("GET", PUBLIC + "/" + id, null, null);
        var calls = IntStream.range(0, 8)
                .mapToObj(i -> http.sendAsync(request, HttpResponse.BodyHandlers.ofString())).toList();
        for (var call : calls) assertEquals(200, call.get().statusCode());
        assertEquals(8, get(ADMIN + "/" + id, admin).get("views").asInt());
    }

    @Test
    void publishedAndHiddenNoticesSurviveFileDatabaseRestart() throws Exception {
        var draft = send("POST", ADMIN, BASIC, admin, 201);
        var shown = send("POST", ADMIN, """
                {"title":"등록 안내","content":"내용","status":"PUBLISHED"}
                """, admin, 201);
        close();
        startServer();
        login();
        assertEquals(draft, get(ADMIN + "/" + draft.get("id").asString(), admin));
        assertEquals(2, get(ADMIN, admin).get("totalElements").asInt());
        assertEquals(1, get(PUBLIC, null).get("totalElements").asInt());
        assertEquals(shown, get(PUBLIC, null).at("/items/0"));
        send("GET", PUBLIC + "/" + draft.get("id").asString(), null, null, 404);
    }

    private JsonNode get(String path, String token) throws Exception {
        return send("GET", path, null, token, 200);
    }

    private HttpRequest request(String method, String path, String body, String token) {
        var builder = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(10));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (body != null) builder.header("Content-Type", "application/json");
        return builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body)).build();
    }

    private JsonNode send(String method, String path, String body, String token, int expected) throws Exception {
        var response = http.send(request(method, path, body, token), HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, response.statusCode(), method + " " + path);
        if (expected == 204 || method.equals("HEAD")) {
            assertEquals("", response.body());
            return null;
        }
        if (method.equals("GET") && path.startsWith(PUBLIC) && expected == 200) {
            assertTrue(response.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
        }
        var json = JSON.readTree(response.body());
        if (expected == 201 && path.equals(ADMIN)) {
            assertEquals(ADMIN + "/" + json.get("id").asString(), response.headers().firstValue("Location").orElseThrow());
        }
        return json;
    }
}
