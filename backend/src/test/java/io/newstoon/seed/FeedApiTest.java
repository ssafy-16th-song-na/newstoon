package io.newstoon.seed;

import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SchemaRegistryConfig;
import com.networknt.schema.SpecificationVersion;
import io.newstoon.NewsToonApplication;
import io.newstoon.ai.GenerationPolicy;
import io.newstoon.batch.NewsToonCreateJob;
import io.newstoon.batch.NewsToonCreateJob.Provider;
import io.newstoon.collection.ArticleEligibility;
import io.newstoon.image.PanelImages;
import io.newstoon.image.PanelStore;
import io.newstoon.persistence.Article;
import io.newstoon.persistence.NewsToonPublisher;
import io.newstoon.storyboard.StoryboardContract;
import io.newstoon.storyboard.StoryboardDocument;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.Banner;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static io.newstoon.seed.SeedExample.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class FeedApiTest {
    private static Schema contract;
    @TempDir Path temp;
    private ConfigurableApplicationContext app;
    private JdbcTemplate db;
    private HttpClient http;
    private URI base;
    private Path uploads;
    private Path seed;

    @BeforeAll
    static void schema() throws IOException {
        var config = SchemaRegistryConfig.builder().formatAssertionsEnabled(true).build();
        contract = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12,
                builder -> builder.schemaRegistryConfig(config)).getSchema(resource("/contracts/feed.schema.json"));
    }

    @BeforeEach
    void start() {
        seed = temp.resolve("seed");
        uploads = temp.resolve("uploads");
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        app = new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).bannerMode(Banner.Mode.OFF)
                .properties("logging.level.root=WARN", "spring.config.location=classpath:/,classpath:/config/")
                .run("--server.port=0", "--NEWSTOON_UPLOAD_ROOT=" + uploads);
        base = URI.create("http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port"));
        db = app.getBean(JdbcTemplate.class);
        http = HttpClient.newHttpClient();
    }

    @AfterEach
    void stop() {
        if (http != null) http.close();
        if (app != null) app.close();
    }

    private HttpResponse<byte[]> request(String path) throws Exception {
        var request = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(10)).GET().build();
        return http.send(request, HttpResponse.BodyHandlers.ofByteArray());
    }

    private JsonNode get(String suffix, int status) throws Exception {
        var response = request("/api/toons" + suffix);
        assertEquals(status, response.statusCode(), suffix);
        assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith("application/json"));
        var payload = JSON.readTree(response.body());
        var errors = contract.validate(payload);
        assertTrue(errors.isEmpty(), errors::toString);
        return payload;
    }

    private void registerBoth() throws IOException {
        policy(seed, "1");
        global(seed);
        var report = app.getBean(SeedImporter.class).run(seed);
        assertEquals(2, report.count(SeedImporter.Status.IMPORTED), report.entries()::toString);
    }

    // #9와 같은 게시 경로를 사용하되 대본과 JPEG는 테스트 자료로 공급한다.
    private long publishGms() throws IOException {
        var dir = policy(temp.resolve("batch"), "1");
        String input = Files.readString(dir.resolve("article.json")).replace("148977582", "148977583");
        var article = JSON.treeToValue(JSON.readTree(input).get("article"), Article.class);
        var decision = app.getBean(ArticleEligibility.class).evaluatePrepared(article, null);
        var board = Files.readString(dir.resolve("storyboard.json")).replace("148977582", "148977583");
        var document = app.getBean(StoryboardContract.class).prepared(board.getBytes(UTF_8), article);
        var images = new ArrayList<byte[]>();
        for (int i = 1; i <= 4; i++) {
            images.add(Files.readAllBytes(dir.resolve("0" + i + ".jpg")));
        }
        var files = app.getBean(PanelStore.class).storePrepared(images);
        return app.getBean(NewsToonPublisher.class).publish(decision, document, "IT", GenerationPolicy.Source.GMS, files);
    }

    @Test
    void duplicateSeedAndMockJobsPreserveBothPublicToons() throws Exception {
        registerBoth();
        var original = publicFeed();
        var repeat = app.getBean(SeedImporter.class).run(seed);
        assertEquals(2, repeat.count(SeedImporter.Status.SKIPPED), repeat.entries()::toString);
        assertTrue(repeat.entries().stream().allMatch(entry -> "DUPLICATE".equals(entry.detail())));
        assertEquals(original, publicFeed());

        var job = app.getBean(NewsToonCreateJob.class);
        var date = LocalDate.of(2026, 12, 9);
        // 임시 업로드 루트에서만 MOCK 전용 폴더 생성을 막는다.
        var blocker = Files.createFile(uploads.resolve("mock"));
        var failure = job.run(Provider.POLICY_BRIEFING, date, GenerationPolicy.Mode.MOCK).getExecutionContext();
        assertEquals("FAILED", failure.getString("result"));
        assertEquals("images", failure.getString("failedStep"));
        assertEquals("STORAGE_FAILED", failure.getString("reason"));
        assertEquals(original, publicFeed());
        Files.delete(blocker);

        for (var provider : Provider.values()) {
            var result = job.run(provider, date, GenerationPolicy.Mode.MOCK).getExecutionContext();
            assertEquals("MOCK_COMPLETED", result.getString("result"));
            assertEquals(original, publicFeed());
        }
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM ai_usage", Integer.class));
    }

    private record PublicFeed(JsonNode page, List<JsonNode> details, List<ByteBuffer> images) { }

    private PublicFeed publicFeed() throws Exception {
        var page = get("", 200);
        assertEquals(2, page.get("totalElements").asInt());
        var details = new ArrayList<JsonNode>();
        var images = new ArrayList<ByteBuffer>();
        for (var card : page.get("items")) {
            var detail = get("/" + card.get("id").asString(), 200);
            details.add(detail);
            assertEquals(card.get("source"), detail.get("source"));
            assertEquals(4, detail.get("cuts").size());
            for (var cut : detail.get("cuts")) {
                var image = request(cut.get("imageUrl").asString());
                assertEquals(200, image.statusCode());
                assertEquals("image/jpeg", image.headers().firstValue("Content-Type").orElseThrow());
                images.add(ByteBuffer.wrap(image.body()));
            }
        }
        assertEquals(8, images.size());
        return new PublicFeed(page, details, images);
    }

    @Test
    void readsBothSourcesAndGmsWithoutWritingViewsOrUsage() throws Exception {
        registerBoth();
        db.execute("ALTER TABLE newstoon ALTER COLUMN toon_id RESTART WITH 9007199254740993");
        long id = publishGms();
        assertEquals(9007199254740993L, id);
        var page = get("", 200);
        assertEquals(page, get("?category=ALL&page=0&size=20", 200));
        assertEquals(3, page.path("totalElements").asInt());
        var cards = page.path("items");
        assertEquals(List.of("IT", "POLICY", "GLOBAL"),
                cards.valueStream().map(item -> item.path("category").asString()).toList());
        assertEquals(Long.toString(id), cards.at("/0/id").asString());
        assertTrue(cards.at("/1/source/author").isNull());
        assertEquals("Khalid Ibrahim", cards.at("/2/source/author").asString());
        assertEquals("CC_BY", cards.at("/2/source/license/code").asString());
        for (var card : cards) {
            assertFalse(card.has("cuts"));
            var detail = (ObjectNode) get("/" + card.get("id").asString(), 200);
            var cuts = detail.remove("cuts");
            assertEquals(card, detail);
            assertEquals(card.get("thumbnailUrl"), cuts.at("/0/imageUrl"));
            for (var cut : cuts) {
                var response = request(cut.get("imageUrl").asString());
                assertEquals(200, response.statusCode());
                assertEquals("image/jpeg", response.headers().firstValue("Content-Type").orElseThrow());
            }
        }
        assertEquals(0, db.queryForObject("SELECT SUM(view_count) FROM newstoon", Integer.class));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM ai_usage", Integer.class));
        // 사전 등록과 개별 게시 호출은 배치 실행 이력을 만들지 않는다.
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM BATCH_JOB_EXECUTION", Integer.class));
    }

    @Test
    void filtersBeforePagingAndKeepsTotalsPastLastPage() throws Exception {
        assertEquals(resource("/contracts/examples/feed-empty.json"), get("", 200));
        db.execute("ALTER TABLE newstoon ALTER COLUMN toon_id RESTART WITH 8");
        registerBoth();
        publishGms();
        var first = get("?category=DOMESTIC&size=1", 200);
        assertEquals(2, first.get("totalElements").asInt());
        assertTrue(first.get("hasNext").asBoolean());
        assertEquals("IT", first.at("/items/0/category").asString());
        var next = get("?category=DOMESTIC&page=1&size=1", 200);
        assertFalse(next.get("hasNext").asBoolean());
        assertEquals("POLICY", next.at("/items/0/category").asString());
        for (String category : List.of("IT", "GLOBAL", "POLICY")) {
            var page = get("?category=" + category, 200);
            assertEquals(1, page.get("totalElements").asInt());
            assertEquals(category, page.at("/items/0/category").asString());
        }
        assertEquals(resource("/contracts/examples/feed-empty.json"), get("?category=SOCIETY", 200));
        var empty = get("?page=2147483647&size=50", 200);
        assertTrue(empty.get("items").isEmpty());
        assertEquals(3, empty.get("totalElements").asInt());
        assertFalse(empty.get("hasNext").asBoolean());
    }

    @Test
    void rejectsInvalidParametersAndDistinguishesMissingIds() throws Exception {
        assertEquals(resource("/contracts/examples/invalid-parameter.json"), get("?size=51", 400));
        for (String query : List.of("category=", "category=global", "category=IT&category=GLOBAL",
                "size=1&size=1", "size=", "size=0", "size=01", "page=1&page=2", "page=-1", "page=1.5",
                "page=00", "page=2147483648", "page=%201")) {
            var error = get("?" + query, 400);
            assertEquals("INVALID_PARAMETER", error.path("code").asString());
            assertEquals(query.substring(0, query.indexOf('=')), error.path("field").asString());
        }
        for (String value : List.of("0", "01", "-1", "abc", "1.0", "1;option", "+1", "9223372036854775808",
                "10000000000000000000", "%E0%A4")) {
            var error = get("/" + value, 400);
            assertEquals("INVALID_PARAMETER", error.path("code").asString());
            assertEquals("toonId", error.path("field").asString());
        }
        assertEquals(resource("/contracts/examples/toon-not-found.json"), get("/9223372036854775807", 404));
        registerBoth();
        assertEquals(get("/1", 200), get("/%31", 200));
    }

    @Test
    void invalidPathEncodingUsesTheSameJsonError() throws Exception {
        // URI.create는 불완전한 % 인코딩을 요청 전에 거부한다.
        var expected = get("/abc", 400);
        for (String raw : List.of("%", "%GG", "%E0%A4")) {
            try (var socket = new Socket(base.getHost(), base.getPort())) {
                socket.setSoTimeout(5000);
                String request = "GET /api/toons/" + raw + " HTTP/1.0\r\nHost: 127.0.0.1\r\n\r\n";
                socket.getOutputStream().write(request.getBytes(UTF_8));
                String response = new String(socket.getInputStream().readAllBytes(), UTF_8);
                var parts = response.split("\r\n\r\n", 2);
                assertTrue(parts[0].startsWith("HTTP/1.1 400") || parts[0].startsWith("HTTP/1.0 400"), response);
                assertTrue(parts[0].contains("application/json"), response);
                assertEquals(expected, JSON.readTree(parts[1]));
            }
        }
    }

    @Test
    void excludesLostCorruptAndMixedGenerationsBeforeComputingTotals() throws Exception {
        registerBoth();
        long latest = publishGms();
        var page = get("", 200);
        var thumb = page.at("/items/0/thumbnailUrl").asString();
        var fourth = uploads.resolve(thumb.substring(1)).resolveSibling("04.jpg");
        var original = Files.readAllBytes(fourth);
        var modified = Files.getLastModifiedTime(fourth);
        Files.write(fourth, new byte[original.length]);
        Files.setLastModifiedTime(fourth, modified);
        var first = get("?size=1", 200);
        assertEquals(2, first.path("totalElements").asInt());
        assertEquals(page.at("/items/1"), first.at("/items/0"));
        assertTrue(first.get("hasNext").asBoolean());
        assertEquals(404, request(thumb).statusCode());
        get("/" + latest, 404);

        Files.write(fourth, original);
        assertEquals(page, get("", 200));
        Files.delete(fourth);
        assertEquals(first, get("?size=1", 200));
        get("/" + latest, 404);

        Files.write(fourth, original);
        db.update("UPDATE newstoon_cut SET image_url = ? WHERE toon_id = ? AND cut_order = 1",
                page.at("/items/1/thumbnailUrl").asString(), latest);
        get("/" + latest, 404);
        assertEquals(first, get("?size=1", 200));
        db.update("UPDATE newstoon_cut SET image_url = ? WHERE toon_id = ? AND cut_order = 1", thumb, latest);
        db.update("DELETE FROM newstoon_cut WHERE toon_id = ? AND cut_order = 2", latest);
        assertEquals(first, get("?size=1", 200));
        get("/" + latest, 404);
    }

    @Test
    void doesNotExposeMockOrUnpublishedRows() throws Exception {
        var dir = policy(seed, "1");
        var doc = JSON.readValue(Files.readAllBytes(dir.resolve("storyboard.json")),
                StoryboardDocument.class);
        var mock = app.getBean(PanelImages.class).generate(GenerationPolicy.Run.mock(), doc, null, null);
        assertTrue(mock.imageUrls().isEmpty());
        assertEquals(404, request("/images/toons/" + mock.generationId() + "/01.jpg").statusCode());
        assertTrue(get("", 200).path("items").isEmpty());

        long id = publishGms();
        db.update("UPDATE newstoon SET generation_source = NULL WHERE toon_id = ?", id);
        get("/" + id, 404);
        assertTrue(get("", 200).path("items").isEmpty());
        db.update("UPDATE newstoon SET generation_source = 'GMS', storyboard_json = NULL WHERE toon_id = ?", id);
        get("/" + id, 404);
        assertTrue(get("", 200).path("items").isEmpty());
    }

    @Test
    void failedCorrectionKeepsThePublishedCardAndAllCuts() throws Exception {
        registerBoth();
        var page = get("", 200);
        String path = "/" + page.at("/items/0/id").asString();
        var before = get(path, 200);
        var file = policy(seed, "2").resolve("storyboard.json");
        var board = JSON.readTree(Files.readAllBytes(file));
        ((ObjectNode) board.at("/storyboard/cuts/2")).put("action", "가".repeat(1025));
        Files.write(file, JSON.writeValueAsBytes(board));
        var report = app.getBean(SeedImporter.class).run(seed);
        assertEquals("PUBLICATION_FAILED", report.entries().getFirst().detail());
        assertEquals(page, get("", 200));
        assertEquals(before, get(path, 200));
        assertEquals(200, request(before.path("thumbnailUrl").asString()).statusCode());
    }

    @Test
    void databaseErrorsNeverExposeInternalDetails() throws Exception {
        db.execute("ALTER TABLE newstoon RENAME TO offline_for_test");
        var error = get("", 500);
        assertEquals("INTERNAL_ERROR", error.get("code").asString());
        assertTrue(error.get("field").isNull());
        assertFalse(error.toString().contains("SELECT"));
        assertEquals(error, get("/1", 500));
    }
}
