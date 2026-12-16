package io.newstoon.seed;

import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import io.newstoon.NewsToonApplication;
import io.newstoon.ai.GenerationPolicy.Source;
import io.newstoon.collection.ArticleEligibility;
import io.newstoon.persistence.*;
import io.newstoon.storyboard.StoryboardDocument;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.node.ObjectNode;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static io.newstoon.seed.SeedExample.*;
import static io.newstoon.seed.SeedImporter.Status.*;
import static org.junit.jupiter.api.Assertions.*;

class SeedImporterTest {
    @TempDir Path temp;
    private Path seed;
    private Path uploads;
    private ConfigurableApplicationContext app;
    private JdbcTemplate db;
    private ArticleMapper articles;
    private NewsToonRepository toons;
    private SeedImporter importer;

    @BeforeEach
    void start() {
        seed = temp.resolve("seed");
        uploads = temp.resolve("uploads");
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        app = new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).web(WebApplicationType.NONE).bannerMode(Banner.Mode.OFF)
                .properties("logging.level.root=WARN", "spring.config.location=classpath:/,classpath:/config/")
                .run("--NEWSTOON_UPLOAD_ROOT=" + uploads);
        db = app.getBean(JdbcTemplate.class);
        articles = app.getBean(ArticleMapper.class);
        toons = app.getBean(NewsToonRepository.class);
        importer = app.getBean(SeedImporter.class);
    }

    @AfterEach
    void stop() {
        app.close();
    }

    @Test
    void importBothTwice() throws IOException {
        if (Boolean.getBoolean("newstoon.seed.example")) {
            seed = Files.createTempDirectory(Path.of("target"), "seed-example-");
            System.out.println("EXAMPLE_SEED=" + seed);
        }
        policy(seed, "1");
        global(seed);
        var first = importer.run(seed);
        assertEquals(2, first.count(IMPORTED), first.entries()::toString);
        var next = importer.run(seed);
        assertEquals(2, next.count(SKIPPED), next.entries()::toString);
        assertTrue(next.entries().stream().allMatch(e -> e.detail().equals("DUPLICATE")));
        assertEquals(2, count("article"));
        assertEquals(2, count("newstoon"));
        assertEquals(8, count("newstoon_cut"));
        assertEquals(0, count("ai_usage"));
        assertEquals(0, db.queryForObject("SELECT SUM(view_count) FROM newstoon", Long.class));
        assertEquals(2, generations());
        verifyDetail("POLICY_BRIEFING", "148977582", null);
        verifyDetail("GLOBAL_VOICES", "urn:sample:1", "Khalid Ibrahim");
    }

    private void verifyDetail(String provider, String key, String author) throws IOException {
        long articleId = articles.findIdBySource(provider, key).orElseThrow();
        var article = articles.findById(articleId).orElseThrow();
        assertEquals(author, article.author());
        long id = toons.findIdByArticle(articleId).orElseThrow();
        var toon = toons.findById(id).orElseThrow();
        assertEquals(Source.PREGENERATED, toon.generationSource());
        var doc = JSON.readValue(toon.storyboardJson(), StoryboardDocument.class);
        assertEquals(key, doc.request().article().articleId());
        var saved = toons.findCuts(id);
        assertEquals(4, saved.size());

        // #10에서 사용할 공개 필드만으로 #2의 상세 응답 스키마를 채울 수 있어야 한다.
        var detail = JSON.createObjectNode().put("id", Long.toString(id)).put("category", toon.category())
                .put("title", toon.title()).put("summary", toon.summary()).put("thumbnailUrl", saved.getFirst().imageUrl());
        var source = detail.putObject("source").put("sourceProvider", article.sourceProvider())
                .put("title", article.title()).put("publisher", article.publisher()).put("author", article.author())
                .put("publishedDate", article.publishedDate().toString()).put("language", article.sourceLang())
                .put("url", article.sourceUrl()).put("adaptation", toon.adaptation());
        source.putObject("license").put("code", article.licenseCode()).put("url", article.licenseUrl());
        var items = detail.putArray("cuts");
        for (var cut : saved) {
            var path = uploads.resolve(cut.imageUrl().substring(1));
            assertTrue(Files.isRegularFile(path));
            assertTrue(toons.hasPublishedImages(path.getParent().getFileName().toString()));
            var scene = doc.storyboard().cuts().get(cut.cutOrder() - 1);
            assertEquals(scene.overlay().captionText(), cut.captionText());
            var node = (ObjectNode) JSON.valueToTree(cut);
            items.add(node.put("beat", scene.beat()));
        }
        var contract = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                .getSchema(resource("/contracts/feed.schema.json"));
        var errors = contract.validate(detail);
        assertTrue(errors.isEmpty(), errors::toString);
    }

    @Test
    void correctionKeepsIdsAndViewsAndRejectsOlderOrConcurrentCopy() throws IOException {
        policy(seed, "9");
        assertEquals(1, importer.run(seed).count(IMPORTED));
        long aid = articles.findIdBySource("POLICY_BRIEFING", "148977582").orElseThrow();
        long id = toons.findIdByArticle(aid).orElseThrow();
        db.update("UPDATE newstoon SET view_count = 17");
        var old = toons.findCuts(id);
        var folder = policy(seed, "10");
        var proposed = JSON.treeToValue(JSON.readTree(Files.readAllBytes(folder.resolve("article.json"))).get("article"),
                Article.class);
        var concurrent = app.getBean(ArticleEligibility.class).evaluatePrepared(proposed, null);
        var board = JSON.readValue(Files.readAllBytes(folder.resolve("storyboard.json")), StoryboardDocument.class);
        var panels = List.of(Files.readAllBytes(folder.resolve("01.jpg")), Files.readAllBytes(folder.resolve("02.jpg")),
                Files.readAllBytes(folder.resolve("03.jpg")), Files.readAllBytes(folder.resolve("04.jpg")));
        assertEquals(1, importer.run(seed).count(CORRECTED));
        var current = toons.findCuts(id);
        assertNotEquals(old, current);
        assertEquals("10", articles.findById(aid).orElseThrow().sourceRevision());
        assertEquals(id, toons.findIdByArticle(aid).orElseThrow());
        assertEquals(17L, db.queryForObject("SELECT view_count FROM newstoon", Long.class));
        assertThrows(IllegalStateException.class, () -> app.getBean(NewsToonPublisher.class)
                .publishPrepared(concurrent, board, "POLICY", panels));
        policy(seed, "9");
        assertEquals("OUTDATED_REVISION", importer.run(seed).entries().getFirst().detail());
        assertEquals(current, toons.findCuts(id));
        assertEquals(2, generations());
        assertEquals(4, count("newstoon_cut"));
    }

    @Test
    void databaseFailureAfterFilesAndCutChangesRestoresPreviousPublication() throws IOException {
        policy(seed, "1");
        assertEquals(1, importer.run(seed).count(IMPORTED));
        long aid = articles.findIdBySource("POLICY_BRIEFING", "148977582").orElseThrow();
        long id = toons.findIdByArticle(aid).orElseThrow();
        var before = toons.findCuts(id);
        var original = toons.findById(id);
        var path = policy(seed, "2").resolve("storyboard.json");
        var doc = (ObjectNode) JSON.readTree(Files.readAllBytes(path));
        ((ObjectNode) doc.at("/storyboard/cuts/2")).put("action", "가".repeat(1025));
        Files.write(path, JSON.writeValueAsBytes(doc));
        assertEquals("PUBLICATION_FAILED", importer.run(seed).entries().getFirst().detail());
        assertEquals("1", articles.findById(aid).orElseThrow().sourceRevision());
        assertEquals(original, toons.findById(id));
        assertEquals(before, toons.findCuts(id));
        assertEquals(1, generations());
        assertTrue(Files.isRegularFile(path.resolveSibling("03.jpg")));
        assertTrue(Files.isRegularFile(uploads.resolve(before.getFirst().imageUrl().substring(1))));
    }

    @Test
    void invalidFilesAreIsolatedAndLaterItemsStillImport() throws IOException {
        var dir = policy(seed, "1");
        Files.delete(dir.resolve("02.jpg"));
        global(seed);
        var report = importer.run(seed);
        assertEquals(1, report.count(IMPORTED));
        assertEquals(1, report.count(FAILED));
        assertTrue(report.entries().getFirst().detail().contains("02.jpg"));
        assertFalse(report.entries().toString().contains(temp.toString()));
        assertEquals(1, count("article"));
        assertEquals(4, count("newstoon_cut"));
        assertEquals(1, generations());
        assertFalse(Files.exists(uploads.resolve("mock")));
    }

    @Test
    void rejectsDamagedWrongSizeAndOversizedPanelsWithoutPublishingCorrection() throws IOException {
        policy(seed, "1");
        assertEquals(1, importer.run(seed).count(IMPORTED));
        var dir = policy(seed, "2");
        var file = dir.resolve("03.jpg");
        Files.write(file, new byte[]{1, 2, 3});
        assertEquals("INVALID_IMAGE cut=3", importer.run(seed).entries().getFirst().detail());
        ImageIO.write(new BufferedImage(540, 960, BufferedImage.TYPE_INT_RGB), "jpg", file.toFile());
        assertEquals("INVALID_IMAGE cut=3", importer.run(seed).entries().getFirst().detail());
        Files.write(file, new byte[1_572_865]);
        assertEquals("UNREADABLE_OR_OVERSIZED 03.jpg", importer.run(seed).entries().getFirst().detail());
        assertEquals(1, generations());
        assertEquals("1", articles.findSource("POLICY_BRIEFING", "148977582").orElseThrow().sourceRevision());
    }

    @Test
    void rejectsInconsistentEvidenceIdentityOrLicenseAndUnknownFields() throws IOException {
        var path = policy(seed, "1").resolve("storyboard.json");
        var original = Files.readAllBytes(path);
        for (String field : List.of("articleId", "sourceRevision", "author", "publisher", "url", "title")) {
            var doc = JSON.readTree(original);
            ((ObjectNode) doc.at("/request/article")).put(field, "mismatch");
            Files.write(path, JSON.writeValueAsBytes(doc));
            assertEquals(1, importer.run(seed).count(FAILED), field);
        }
        for (String key : List.of("/request/article/evidence/0", "/request/article/license", "/storyboard/cuts/0")) {
            var doc = JSON.readTree(original);
            var node = (ObjectNode) doc.at(key);
            node.put(node.has("text") ? "text" : node.has("code") ? "code" : "unexpected", "mismatch");
            Files.write(path, JSON.writeValueAsBytes(doc));
            assertEquals(1, importer.run(seed).count(FAILED), key);
        }
        assertEquals(0, count("article"));
        assertFalse(Files.exists(uploads));
    }

    @Test
    void malformedArticleAndBadJsonNeverStopTheNextFolder() throws IOException {
        var file = policy(seed, "1").resolve("article.json");
        var input = Files.readString(file);
        global(seed);
        for (String invalid : List.of("", "{", input + " {}", input.replace("\"1\"", "1"),
                input.replace("\"POLICY\"", "\"GLOBAL\""), input.replace("KOGL_1", "KOGL_2"))) {
            Files.writeString(file, invalid);
            var report = importer.run(seed);
            assertEquals(2, report.entries().size());
            assertEquals(1, report.count(FAILED));
            assertEquals(FAILED, report.entries().getFirst().status());
            assertEquals(1, count("article"));
        }
        assertEquals(1, generations());
    }

    @Test
    void globalCreditsAreRequiredAndCheckedOffline() throws IOException {
        assertTrue(importer.run(seed).failed());
        var path = global(seed).resolve("article.json");
        var data = (ObjectNode) JSON.readTree(Files.readAllBytes(path));
        var html = data.path("rightsHtml").asString();
        for (String text : List.of("", html.replace("Khalid Ibrahim", "Someone else"),
                html.replace("by/3.0", "by-nc/3.0"), html.replace("Bahrain", "not matching"))) {
            data.put("rightsHtml", text);
            Files.write(path, JSON.writeValueAsBytes(data));
            assertEquals("UNVERIFIED_LICENSE", importer.run(seed).entries().getFirst().detail());
        }
        assertEquals(0, count("article"));
        assertEquals(0, count("ai_usage"));
    }

    private int count(String table) {
        return db.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private long generations() throws IOException {
        try (var dirs = Files.list(uploads.resolve("images/toons"));
             var staging = Files.list(uploads.resolve(".staging"))) {
            assertTrue(staging.findAny().isEmpty());
            return dirs.count();
        }
    }
}
