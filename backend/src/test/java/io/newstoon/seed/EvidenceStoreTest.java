package io.newstoon.seed;

import io.newstoon.NewsToonApplication;
import io.newstoon.persistence.ArticleMapper;
import io.newstoon.persistence.NewsToonRepository;
import io.newstoon.rag.ArticleEvidence;
import io.newstoon.rag.EvidenceImporter;
import io.newstoon.rag.EvidenceStore;
import io.newstoon.rag.EvidenceStore.Changes;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static io.newstoon.seed.SeedExample.*;
import static org.junit.jupiter.api.Assertions.*;

class EvidenceStoreTest {
    @TempDir Path temp;
    private ConfigurableApplicationContext app;
    private JdbcTemplate db;
    private EvidenceStore store;
    private EvidenceImporter importer;
    private ObjectNode data;
    private long policyId;
    private long policyToon;
    private long globalToon;

    @BeforeEach
    void start() throws IOException {
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        app = new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).web(WebApplicationType.NONE).bannerMode(Banner.Mode.OFF)
                .properties("logging.level.root=WARN", "spring.config.location=classpath:/,classpath:/config/")
                .run("--NEWSTOON_UPLOAD_ROOT=" + temp.resolve("uploads"));
        db = app.getBean(JdbcTemplate.class);
        store = app.getBean(EvidenceStore.class);
        importer = app.getBean(EvidenceImporter.class);
        data = resource("/contracts/rag/evidence.json");
        var seed = temp.resolve("seed");
        // 기사 ID와 뉴스툰 ID가 우연히 같아서 잘못된 조인이 통과하지 않도록 한다.
        db.execute("ALTER TABLE newstoon ALTER COLUMN toon_id RESTART WITH 501");
        forEvidence(seed);
        var report = app.getBean(SeedImporter.class).run(seed);
        assertEquals(2, report.count(SeedImporter.Status.IMPORTED), report.entries()::toString);
        var articles = app.getBean(ArticleMapper.class);
        var toons = app.getBean(NewsToonRepository.class);
        policyId = articles.findIdBySource("POLICY_BRIEFING", "148977599").orElseThrow();
        policyToon = toons.findIdByArticle(policyId).orElseThrow();
        long globalId = articles.findIdBySource("GLOBAL_VOICES", "https://globalvoices.org/?p=861534").orElseThrow();
        globalToon = toons.findIdByArticle(globalId).orElseThrow();
    }

    @AfterEach
    void close() {
        if (app != null) app.close();
    }

    private Changes runImport() throws IOException {
        var file = temp.resolve("evidence.json");
        Files.write(file, JSON.writeValueAsBytes(data));
        return importer.run(file);
    }

    private ObjectNode node(String path) {
        return (ObjectNode) data.at(path);
    }

    @Test
    void importTwice() throws IOException {
        if (Boolean.getBoolean("newstoon.rag.example")) {
            var example = Files.createTempDirectory(Path.of("target"), "rag-seed-");
            forEvidence(example);
            System.out.println("RAG_SEED=" + example);
        }
        assertNotEquals(policyId, policyToon);
        assertEquals(new Changes(4, 0, 0), runImport());
        var domestic = store.findByToonId(policyToon);
        var global = store.findByToonId(globalToon);
        assertEquals(2, domestic.size());
        assertEquals(2, global.size());
        assertEquals(policyId, domestic.getFirst().articleId());
        assertEquals("14", domestic.getFirst().sourceRevision());
        assertNull(global.getFirst().sourceRevision());
        assertEquals("eu-dpp", domestic.getLast().document().id());
        assertEquals("gchr", global.getLast().document().id());
        for (int i = 0; i < 2; i++) {
            var items = i == 0 ? domestic : global;
            var expected = JSON.treeToValue(data.at("/articles/" + i), ArticleEvidence.class);
            assertEquals(expected.documents(), items.stream().map(EvidenceStore.Stored::document).toList());
        }
        assertEquals(new Changes(0, 0, 4), runImport());
        assertEquals(domestic, store.findByToonId(policyToon));
        assertEquals(global, store.findByToonId(globalToon));
        assertTrue(store.findByToonId(Long.MAX_VALUE).isEmpty());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM ai_usage", Integer.class));
        assertEquals(0, db.queryForObject("SELECT SUM(view_count) FROM newstoon", Long.class));
    }

    @Test
    void concurrentRegistrationKeepsOneCopy() throws Exception {
        var group = JSON.treeToValue(data.at("/articles/0"), ArticleEvidence.class);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Callable<Changes> attempt = () -> {
                start.await();
                return store.save(policyId, group);
            };
            var first = pool.submit(attempt);
            var second = pool.submit(attempt);
            start.countDown();
            var total = first.get(10, TimeUnit.SECONDS).plus(second.get(10, TimeUnit.SECONDS));
            assertEquals(new Changes(2, 0, 2), total);
            assertEquals(2, store.findByToonId(policyToon).size());
        }
    }

    @Test
    void originalAttributionMustMatchAndSupplementCanBeUpdatedAlone() throws IOException {
        node("/articles/1/documents/0").put("author", "Wrong author");
        assertThrows(IllegalArgumentException.class, this::runImport);
        assertTrue(store.findByToonId(policyToon).isEmpty());
        data = resource("/contracts/rag/evidence.json");
        runImport();
        var before = store.findByToonId(policyToon);
        node("/articles/0/documents/1/passages/0").put("text", "보완한 문단");
        var group = JSON.treeToValue(data.at("/articles/0"), ArticleEvidence.class);
        var part = new ArticleEvidence(group.sourceProvider(), group.sourceArticleKey(), group.sourceRevision(),
                List.of(group.documents().getLast()));
        assertEquals(new Changes(0, 1, 0), store.save(policyId, part));
        var after = store.findByToonId(policyToon);
        assertEquals(before.getFirst(), after.getFirst());
        assertEquals(2, after.getLast().version());
        assertEquals(new Changes(0, 0, 1), store.save(policyId, part));
    }

    @Test
    void updateRetainsIdentityAndRejectsOlderData() throws IOException {
        runImport();
        var old = store.findByToonId(policyToon);
        var other = store.findByToonId(globalToon);
        node("/articles/0/documents/1").put("title", "수정 제목").put("publisher", "제공처")
                .put("url", "https://example.org/new").put("updatedOn", "2026-12-19");
        node("/articles/0/documents/1/passages/0").put("text", "새 안내");
        assertEquals(new Changes(0, 1, 3), runImport());
        var current = store.findByToonId(policyToon);
        assertEquals(old.getFirst(), current.getFirst());
        assertEquals(old.getLast().documentId(), current.getLast().documentId());
        assertEquals(2, current.getLast().version());
        var doc = current.getLast().document();
        assertEquals("수정 제목", doc.title());
        assertEquals("제공처", doc.publisher());
        assertEquals("https://example.org/new", doc.url());
        assertEquals(LocalDate.of(2026, 12, 19), doc.updatedOn());
        assertEquals("새 안내", doc.passages().getFirst().text());
        assertEquals(other, store.findByToonId(globalToon));
        data = resource("/contracts/rag/evidence.json");
        assertThrows(IllegalArgumentException.class, this::runImport);
        assertEquals(current, store.findByToonId(policyToon));
    }

    @Test
    void rejectsWrongArticleIdAndRollsBackWholeFile() {
        var policy = JSON.treeToValue(data.at("/articles/0"), ArticleEvidence.class);
        var foreign = JSON.treeToValue(data.at("/articles/1"), ArticleEvidence.class);
        assertThrows(IllegalArgumentException.class, () -> store.save(Long.MAX_VALUE, policy));
        assertThrows(IllegalArgumentException.class, () -> store.save(policyToon, policy));
        assertThrows(IllegalArgumentException.class, () -> store.save(policyId, foreign));
        node("/articles/1").put("sourceArticleKey", "urn:not-registered");
        assertThrows(IllegalArgumentException.class, this::runImport);
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM article_document", Integer.class));
    }

    @Test
    void correctionHidesOldEvidenceUntilReviewed() throws IOException {
        runImport();
        assertEquals(1, db.update("UPDATE article SET source_revision = '15' WHERE article_id = ?", policyId));
        assertTrue(store.findByToonId(policyToon).isEmpty());
        assertThrows(IllegalArgumentException.class, this::runImport);
        node("/articles/0").put("sourceRevision", "15");
        assertEquals(new Changes(0, 2, 2), runImport());
        assertEquals(2, store.findByToonId(policyToon).size());
        assertTrue(store.findByToonId(policyToon).stream().allMatch(d -> "15".equals(d.sourceRevision())));
    }

    @Test
    void rejectsDuplicateLinksKeysAndForeignOriginals() throws IOException {
        var supplement = node("/articles/0/documents/1");
        supplement.put("id", "k-dpp");
        assertThrows(IllegalArgumentException.class, this::runImport);
        supplement.put("id", "eu-dpp").put("url", data.at("/articles/0/documents/0/url").asString());
        assertThrows(IllegalArgumentException.class, this::runImport);
        data = resource("/contracts/rag/evidence.json");
        node("/articles/0/documents/0").put("url", "https://example.org/wrong-article");
        assertThrows(IllegalArgumentException.class, this::runImport);
        assertTrue(store.findByToonId(policyToon).isEmpty());
    }

    @Test
    void rejectsBrokenCitationsAndQuestionFiles() throws IOException {
        node("/articles/1/documents/1/passages/1").put("id", "rajab-role");
        assertThrows(IllegalArgumentException.class, this::runImport);
        data = resource("/contracts/rag/evidence.json");
        node("/articles/1/documents/1").put("url", "javascript:invalid");
        assertThrows(IllegalArgumentException.class, this::runImport);
        data = resource("/contracts/rag/questions.json");
        assertThrows(IllegalArgumentException.class, this::runImport);
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM article_document", Integer.class));
    }
}
