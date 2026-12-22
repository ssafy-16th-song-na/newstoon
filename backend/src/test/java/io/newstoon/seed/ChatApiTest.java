package io.newstoon.seed;

import com.sun.net.httpserver.HttpServer;
import io.newstoon.NewsToonApplication;
import io.newstoon.ai.GenerationPolicy;
import io.newstoon.ai.UnavailableChat;
import io.newstoon.collection.ArticleEligibility;
import io.newstoon.image.PanelStore;
import io.newstoon.persistence.Article;
import io.newstoon.persistence.NewsToonPublisher;
import io.newstoon.rag.EvidenceImporter;
import io.newstoon.storyboard.StoryboardContract;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.Banner;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.InetSocketAddress;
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
import java.util.concurrent.atomic.AtomicInteger;

import static io.newstoon.seed.SeedExample.*;
import static org.junit.jupiter.api.Assertions.*;

class ChatApiTest {
    @TempDir Path temp;
    private final AtomicInteger calls = new AtomicInteger();
    private HttpServer provider;
    private ConfigurableApplicationContext app;
    private HttpClient client;
    private URI base;
    private JdbcTemplate db;
    private String policyId;
    private String globalId;

    private void start(Class<?>... extra) throws IOException {
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/", exchange -> {
            calls.incrementAndGet();
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
        });
        provider.start();
        var endpoint = "http://127.0.0.1:" + provider.getAddress().getPort();
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        app = new SpringApplicationBuilder(NewsToonApplication.class).sources(extra)
                .environment(env).bannerMode(Banner.Mode.OFF)
                .properties("logging.level.root=WARN", "spring.config.location=classpath:/,classpath:/config/")
                .run("--server.port=0", "--NEWSTOON_UPLOAD_ROOT=" + temp.resolve("uploads"),
                        "--NEWSTOON_GMS_ENABLED=true", "--NEWSTOON_CHAT_BASE_URL=" + endpoint,
                        "--NEWSTOON_STORYBOARD_BASE_URL=" + endpoint, "--NEWSTOON_EMBEDDING_BASE_URL=" + endpoint);
        base = URI.create("http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port"));
        db = app.getBean(JdbcTemplate.class);
        client = HttpClient.newHttpClient();
        db.execute("ALTER TABLE newstoon ALTER COLUMN toon_id RESTART WITH 9007199254740993");

        var seed = temp.resolve("seed");
        forEvidence(seed);
        // 국내는 배치 게시 경로에 합성 결과를 공급한다. 해외는 사전 제작본으로 등록한다.
        var dir = seed.resolve("policy/product-passport");
        var input = JSON.readTree(Files.readAllBytes(dir.resolve("article.json")));
        var article = JSON.treeToValue(input.get("article"), Article.class);
        var decision = app.getBean(ArticleEligibility.class).evaluatePrepared(article, null);
        var board = app.getBean(StoryboardContract.class).prepared(Files.readAllBytes(dir.resolve("storyboard.json")), article);
        var images = new ArrayList<byte[]>();
        for (int i = 1; i <= 4; i++) images.add(Files.readAllBytes(dir.resolve("0" + i + ".jpg")));
        var files = app.getBean(PanelStore.class).storePrepared(images);
        policyId = Long.toString(app.getBean(NewsToonPublisher.class)
                .publish(decision, board, "POLICY", GenerationPolicy.Source.GMS, files));
        var report = app.getBean(SeedImporter.class).run(seed);
        assertEquals(1, report.count(SeedImporter.Status.IMPORTED), report::summary);
        globalId = db.queryForObject("SELECT toon_id FROM newstoon WHERE generation_source='PREGENERATED'", String.class);
        assertEquals("9007199254740993", policyId);
        var evidence = temp.resolve("evidence.json");
        Files.write(evidence, JSON.writeValueAsBytes(resource("/contracts/rag/evidence.json")));
        assertEquals(4, app.getBean(EvidenceImporter.class).run(evidence).inserted());
    }

    @AfterEach
    void stop() {
        try {
            assertEquals(0, calls.get());
            if (db != null) {
                assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM ai_usage", Integer.class));
                assertEquals(0L, db.queryForObject("SELECT SUM(view_count) FROM newstoon", Long.class));
            }
        } finally {
            if (client != null) client.close();
            if (app != null) app.close();
            if (provider != null) provider.stop(0);
        }
    }

    private JsonNode post(String path, String body, String token, int status) throws Exception {
        var req = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        if (token != null) req.header("Authorization", "Bearer " + token);
        var response = client.send(req.build(), HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(status, response.statusCode(), path);
        assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith("application/json"));
        return JSON.readTree(response.body());
    }

    private static String path(String id) {
        return "/api/toons/" + id + "/chat";
    }

    private JsonNode suggestions(String id, int status) throws Exception {
        var req = HttpRequest.newBuilder(base.resolve(path(id) + "/suggestions"))
                .timeout(Duration.ofSeconds(10)).GET().build();
        var res = client.send(req, HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(status, res.statusCode(), id);
        var body = JSON.readTree(res.body());
        if (status != 200) return body;
        assertEquals("LOCAL", res.headers().firstValue("X-NewsToon-Chat-Mode").orElseThrow());
        assertEquals(id, body.path("toonId").asString());
        assertTrue(body.path("questions").isArray());
        assertEquals(2, body.size());
        return body.path("questions");
    }

    @Test
    void suggestionCatalogMatchesAllTwentyReviewedArticles() throws Exception {
        var demo = resource("/contracts/rag/demo-evidence.json").path("articles");
        JsonNode catalog;
        try (var stream = getClass().getResourceAsStream("/chat-suggestions.json")) {
            catalog = JSON.readTree(stream);
        }
        assertEquals(20, demo.size());
        assertEquals(29, catalog.size()); // 시연 20편 + 팀 자료 전용 9편
        for (var article : demo) {
            var entry = catalog.valueStream().filter(row ->
                    row.path("sourceProvider").equals(article.path("sourceProvider"))
                    && row.path("sourceArticleKey").equals(article.path("sourceArticleKey"))
                    && row.path("sourceRevision").equals(article.path("sourceRevision"))).findFirst().orElseThrow();
            var questions = entry.path("questions");
            assertTrue(questions.size() >= 3);
            assertEquals(questions.size(), questions.valueStream().map(q -> q.path("question")).distinct().count());
            for (var item : questions) {
                var text = item.path("question").asString();
                var anchor = item.path("anchor").asString();
                assertFalse(text.isBlank() || anchor.isBlank());
                assertTrue(text.codePointCount(0, text.length()) <= 300);
                assertTrue(article.path("documents").valueStream().flatMap(d -> d.path("passages").valueStream())
                        .anyMatch(p -> p.path("id").equals(item.path("passageId"))
                                && p.path("text").asString().contains(anchor)), text);
            }
        }
    }

    @Test
    void listsOnlyQuestionsSupportedByThisPublishedArticlesCurrentIndex() throws Exception {
        start();
        var policy = suggestions(policyId, 200);
        assertEquals(3, policy.size());
        for (var q : policy) assertEquals("ANSWERED", ask(policyId, q.asString()).path("status").asString());
        // 기존 두 편짜리 예제에는 해외 기사 초기 활동 문단이 없다.
        var global = suggestions(globalId, 200);
        assertEquals(2, global.size());
        assertTrue(global.get(0).asString().contains("라자브"));
        assertTrue(global.get(1).asString().contains("언어"));
        db.update("UPDATE article_passage SET passage_text='변경된 본문' WHERE passage_id='eu-dpp-scan'");
        assertEquals(2, suggestions(policyId, 200).size());
        db.update("UPDATE article SET source_revision='15' WHERE source_provider='POLICY_BRIEFING'");
        assertEquals(0, suggestions(policyId, 200).size());
        assertEquals(global, suggestions(globalId, 200));
        db.update("DELETE FROM article_passage");
        assertEquals(0, suggestions(globalId, 200).size());
        db.update("UPDATE newstoon SET storyboard_json=NULL WHERE generation_source='PREGENERATED'");
        assertEquals(suggestions("999", 404), suggestions(globalId, 404));
        assertEquals("toonId", suggestions("9223372036854775808", 400).path("field").asString());
    }

    private JsonNode ask(String id, String question) throws Exception {
        return post(path(id), JSON.writeValueAsString(Map.of("question", question)), null, 200);
    }

    @Test
    void verifiesAllTenQuestionsAgainstTheirOwnPassages() throws Exception {
        start();
        int answered = 0;
        int insufficient = 0;
        var evidence = resource("/contracts/rag/evidence.json");
        for (var item : resource("/contracts/rag/questions.json").path("cases")) {
            boolean domestic = "102".equals(item.path("exampleToonId").asString());
            var id = domestic ? policyId : globalId;
            var result = ask(id, item.path("question").asString());
            assertEquals(id, result.path("toonId").asString());
            assertTrue(result.path("toonId").isString());
            assertEquals("LOCAL", result.path("answerType").asString());
            var expected = item.path("evidenceIds").valueStream().map(n -> n.asString()).toList();
            var citations = result.path("citations");
            assertTrue(citations.isArray());
            assertEquals(expected.size(), citations.size(), item.path("id").asString());
            if (expected.isEmpty()) {
                assertInsufficient(result);
                insufficient++;
                continue;
            }
            assertEquals("ANSWERED", result.path("status").asString());
            var docs = evidence.at(domestic ? "/articles/0/documents" : "/articles/1/documents");
            var actualIds = new ArrayList<String>();
            var excerpts = new ArrayList<String>();
            for (var citation : citations) {
                var passageId = citation.path("passageId").asString();
                actualIds.add(passageId);
                int number = actualIds.size();
                assertEquals(number, citation.path("number").asInt());
                assertEquals(1, citation.path("partNo").asInt());
                var doc = docs.valueStream().filter(d -> d.path("passages").valueStream()
                        .anyMatch(p -> passageId.equals(p.path("id").asString()))).findFirst().orElseThrow();
                var p = doc.path("passages").valueStream().filter(v -> passageId.equals(v.path("id").asString()))
                        .findFirst().orElseThrow();
                for (String field : List.of("kind", "publisher", "title", "url", "updatedOn")) {
                    assertEquals(doc.path(field), citation.path(field), field);
                }
                assertEquals(p.path("locator"), citation.path("locator"));
                excerpts.add(p.path("text").asString() + " [" + number + "]");
            }
            assertTrue(actualIds.containsAll(expected));
            assertEquals(String.join("\n\n", excerpts), result.path("answer").asString());
            answered++;
        }
        assertEquals(6, answered);
        assertEquals(4, insufficient);
    }

    private static void assertInsufficient(JsonNode result) {
        assertEquals("INSUFFICIENT_EVIDENCE", result.path("status").asString());
        assertTrue(result.path("citations").isArray() && result.path("citations").isEmpty());
        assertTrue(result.path("answer").asString().contains("답하기 어렵습니다"));
    }

    @Test
    void rechecksTheToonAndItsCurrentEvidenceOnEveryQuestion() throws Exception {
        start();
        var question = "키오스크";
        var policy = ask(policyId, question);
        assertEquals("eu-dpp-devices", policy.at("/citations/0/passageId").asString());
        assertInsufficient(ask(globalId, question));
        assertEquals(policy, ask(policyId, question));
        assertInsufficient(ask(policyId, "키오스크 이용자는 몇 명인가요?"));
        assertInsufficient(ask(policyId, "키오스크 설치 날짜는 언제인가요?"));

        db.update("UPDATE article SET source_revision='15' WHERE source_provider='POLICY_BRIEFING'");
        assertInsufficient(ask(policyId, question));
        db.update("UPDATE newstoon SET storyboard_json=NULL WHERE generation_source='PREGENERATED'");
        var hidden = post(path(globalId), "{\"question\":\"걸프\"}", null, 404);
        assertEquals("TOON_NOT_FOUND", hidden.path("code").asString());
        assertEquals(hidden, post(path("999"), "{\"question\":\"걸프\"}", null, 404));
    }

    @Test
    void usesUpdatedEvidenceForNumbersAndCitationsInsteadOfGuessingFromTheTopic() throws Exception {
        start();
        assertInsufficient(ask(policyId, "키오스크 비용"));
        assertInsufficient(ask(globalId, "라자브가 2024년에 걸프 인권센터 설립을 주도했나요?"));
        var data = resource("/contracts/rag/evidence.json");
        var doc = (ObjectNode) data.at("/articles/0/documents/1");
        doc.put("title", "변경된 이용 안내").put("url", "https://example.org/kiosk");
        ((ObjectNode) doc.at("/passages/1"))
                .put("text", "키오스크 이용자는 120명이며 이용 요금은 500원입니다. 설치 날짜는 2026년 4월 2일입니다.");
        var file = temp.resolve("updated.json");
        Files.write(file, JSON.writeValueAsBytes(data));
        assertEquals(1, app.getBean(EvidenceImporter.class).run(file).updated());
        for (var q : List.of("키오스크 이용자는 몇 명인가요?", "키오스크 이용 요금", "키오스크 설치 날짜는 언제인가요?")) {
            var result = ask(policyId, q);
            assertEquals("ANSWERED", result.path("status").asString());
            assertTrue(result.path("answer").asString().contains("120명"));
            assertEquals("https://example.org/kiosk", result.at("/citations/0/url").asString());
            assertEquals("변경된 이용 안내", result.at("/citations/0/title").asString());
        }
    }

    @Test
    void validatesTheIdAndAcceptsOnlyOneQuestion() throws Exception {
        start();
        for (var id : List.of("0", "01", "1a", "-1", "9223372036854775808")) {
            assertEquals("toonId", post(path(id), "{\"question\":\"QR\"}", null, 400).path("field").asString());
        }
        for (var json : List.of("", "{", "null", "[]", "{}", "{\"question\":null}", "{\"question\":\" \\t\"}",
                "{\"question\":123}", "{\"question\":\"가\",\"question\":\"나\"}", "{\"question\":\"가\"} {}",
                "{\"question\":\"가\",\"toonId\":102}", "{\"question\":\"가\",\"history\":[]}",
                "{\"question\":\"가\",\"mode\":\"GMS\"}", "{\"question\":\"가\",\"citations\":[]}",
                JSON.writeValueAsString(Map.of("question", "😀".repeat(301))))) {
            var error = post(path(policyId), json, null, 400);
            assertEquals("INVALID_PARAMETER", error.path("code").asString());
            assertEquals("question", error.path("field").asString());
        }
        assertInsufficient(ask(globalId, "😀".repeat(300)));
    }

    @Test
    void signedInAndGuestReadersGetTheSameAnswer() throws Exception {
        start();
        var login = Map.of("email", "chat@example.org", "password", "pass-test-1234");
        var body = JSON.createObjectNode().put("email", login.get("email")).put("password", login.get("password"))
                .put("nickname", "문답독자");
        post("/api/auth/signup", body.toString(), null, 201);
        var token = post("/api/auth/login", JSON.writeValueAsString(login), null, 200).path("accessToken").asString();
        var question = "{\"question\":\"아랍어\"}";
        var guest = post(path(globalId), question, null, 200);
        assertEquals("gchr-outreach", guest.at("/citations/0/passageId").asString());
        assertEquals(guest, post(path(globalId), question, token, 200));
        post(path(globalId), question, "bad-token", 401);
        post("/api/toons/" + globalId + "/like", "{}", null, 401);
    }

    @Test
    void distinguishesProviderFailureFromNoEvidenceAndDatabaseFailure() throws Exception {
        start(UnavailableChat.class);
        assertInsufficient(ask(globalId, "키오스크"));
        var question = "{\"question\":\"키오스크\"}";
        var upstream = post(path(policyId), question, null, 502);
        assertEquals("AI_UNAVAILABLE", upstream.path("code").asString());
        assertFalse(upstream.toString().contains("test-provider-internal-detail"));
        assertFalse(upstream.has("answer"));
        db.execute("ALTER TABLE article_passage RENAME TO unavailable_passages");
        var failure = post(path(policyId), question, null, 500);
        assertEquals("INTERNAL_ERROR", failure.path("code").asString());
        assertFalse(failure.toString().contains("article_passage"));
    }
}
