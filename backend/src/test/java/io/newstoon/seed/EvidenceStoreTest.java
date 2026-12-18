package io.newstoon.seed;

import com.sun.net.httpserver.HttpServer;
import io.newstoon.NewsToonApplication;
import io.newstoon.persistence.ArticleMapper;
import io.newstoon.persistence.NewsToonRepository;
import io.newstoon.rag.ArticleEvidence;
import io.newstoon.rag.EvidenceImporter;
import io.newstoon.rag.EvidenceStore;
import io.newstoon.rag.EvidenceStore.Changes;
import io.newstoon.rag.PassageIndex;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static io.newstoon.seed.SeedExample.*;
import static org.junit.jupiter.api.Assertions.*;

class EvidenceStoreTest {
    @TempDir Path temp;
    private ConfigurableApplicationContext app;
    private JdbcTemplate db;
    private EvidenceStore store;
    private EvidenceImporter importer;
    private PassageIndex index;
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
        index = app.getBean(PassageIndex.class);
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
        assertEquals(1, index.search(policyToon, "재활용", 1).getFirst().documentVersion());
        assertEquals(2, index.search(policyToon, "보완한", 1).getFirst().documentVersion());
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
        assertTrue(index.search(policyToon, "키오스크", 2).isEmpty());
        assertThrows(IllegalArgumentException.class, this::runImport);
        node("/articles/0").put("sourceRevision", "15");
        assertEquals(new Changes(0, 2, 2), runImport());
        assertEquals(2, store.findByToonId(policyToon).size());
        assertEquals(2, index.search(policyToon, "키오스크", 1).getFirst().documentVersion());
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

    @Test
    void indexesAndRebuildsPreparedEvidenceWithoutExternalCalls() throws IOException {
        var requests = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
        });
        server.start();
        try {
            var url = "http://127.0.0.1:" + server.getAddress().getPort();
            app.getEnvironment().getPropertySources().addFirst(new MapPropertySource("local-only",
                    Map.of("NEWSTOON_EMBEDDING_BASE_URL", url)));
            assertEquals(new Changes(4, 0, 0), runImport());
            assertEquals(6, partCount());
            var domestic = index.search(policyToon, "포장에 표시된 QR 코드를 스캔", 1);
            var global = index.search(globalToon, "영어와 아랍어로 보고서 발행", 1);
            assertEquals("eu-dpp-scan", domestic.getFirst().passageId());
            assertEquals("gchr-outreach", global.getFirst().passageId());
            assertTrue(index.search(policyToon, "아랍어", 3).isEmpty());
            assertTrue(index.search(globalToon, "키오스크", 3).isEmpty());
            assertTrue(index.search(policyId, "스캔", 3).isEmpty());
            assertTrue(index.search(policyToon, "?!", 1).isEmpty());

            for (int i = 0; i < 2; i++) {
                if (i == 1) db.update("DELETE FROM article_passage"); // #24에서 등록해 색인이 없는 DB
                assertEquals(new Changes(0, 0, 4), runImport());
                assertEquals(6, partCount());
                assertEquals(domestic, index.search(policyToon, "포장에 표시된 QR 코드를 스캔", 1));
                assertEquals(global, index.search(globalToon, "영어와 아랍어로 보고서 발행", 1));
            }
            node("/articles/0/documents/1/passages/0").put("text", "안내문을 열어 보세요.");
            assertEquals(new Changes(0, 1, 3), runImport());
            assertTrue(index.search(policyToon, "스캔", 1).isEmpty());
            assertEquals(2, index.search(policyToon, "안내문", 1).getFirst().documentVersion());
            assertEquals(0, requests.get());
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM ai_usage", Integer.class));
        } finally {
            server.stop(0);
        }
    }

    private int partCount() {
        return db.queryForObject("SELECT COUNT(*) FROM article_passage", Integer.class);
    }

    @Test
    void returnsTheExpectedPassagesForTheSixAnswerableExamples() throws IOException {
        runImport();
        int checked = 0;
        for (var item : resource("/contracts/rag/questions.json").path("cases")) {
            var expected = new HashSet<String>();
            for (var id : item.path("evidenceIds")) expected.add(id.asString());
            if (expected.isEmpty()) continue; // 근거 부족 판단은 후보 검색 이후에 수행한다.
            long toonId = switch (item.path("exampleToonId").asString()) {
                case "102" -> policyToon;
                case "101" -> globalToon;
                default -> throw new AssertionError("알 수 없는 예시 뉴스툰");
            };
            var hits = index.search(toonId, item.path("question").asString(), expected.size());
            assertEquals(expected, new HashSet<>(hits.stream().map(PassageIndex.Hit::passageId).toList()),
                    item.path("id").asString());
            checked++;
        }
        assertEquals(6, checked);
    }

    @Test
    void removesDeletedPassagesAndRestoresPreviousIndexOnRollback() throws IOException {
        runImport();
        var original = index.search(policyToon, "키오스크", 3);
        assertEquals("eu-dpp-devices", original.getFirst().passageId());
        var supplement = node("/articles/0/documents/1");
        supplement.withArray("passages").remove(1);
        node("/articles/0/documents/1/passages/0").put("text", "점자 안내를 제공합니다.");
        node("/articles/1/documents/0").put("author", "Wrong author");
        assertThrows(IllegalArgumentException.class, this::runImport);
        assertEquals(original, index.search(policyToon, "키오스크", 3));
        assertTrue(index.search(policyToon, "점자", 3).isEmpty());

        node("/articles/1/documents/0").put("author", "Khalid Ibrahim");
        assertEquals(new Changes(0, 1, 3), runImport());
        assertEquals(5, partCount());
        assertTrue(index.search(policyToon, "키오스크", 3).isEmpty());
        assertTrue(index.search(policyToon, "스캔", 3).isEmpty());
        var replacement = index.search(policyToon, "점자", 1).getFirst();
        assertEquals(original.getFirst().documentId(), replacement.documentId());
        assertEquals(2, replacement.documentVersion());
        assertEquals("eu-dpp-scan", replacement.passageId());
        assertEquals(1, index.search(globalToon, "긴급", 1).getFirst().documentVersion());
    }

    @Test
    void splitsLinesAndLongTextWithoutBreakingCitationsOrSurrogatePairs() throws IOException {
        String longLine = "가".repeat(511) + "😀" + "도서관";
        node("/articles/0/documents/1/passages/0").put("text", "  첫문단  \r\n\n" + longLine + "\u2028마지막");
        runImport();
        assertEquals(9, partCount());
        var parts = db.queryForList("""
                SELECT passage_text FROM article_passage WHERE passage_id = 'eu-dpp-scan' ORDER BY part_no
                """, String.class);
        assertEquals(List.of("첫문단", "가".repeat(511) + "😀", "도서관", "마지막"), parts);
        var hit = index.search(policyToon, "도서관", 1).getFirst();
        assertEquals("eu-dpp-scan", hit.passageId());
        assertEquals(3, hit.partNo());
        assertEquals(data.at("/articles/0/documents/1/passages/0/locator").asString(), hit.locator());
        node("/articles/0/documents/1/passages/0").put("text", "새문단");
        runImport();
        assertEquals(6, partCount());
        assertTrue(index.search(policyToon, "도서관", 1).isEmpty());
    }

    @Test
    void skipsOutdatedVersionAndIncompatibleEncoder() throws IOException {
        runImport();
        db.update("UPDATE article_passage SET document_version = 2 WHERE passage_id = 'k-dpp-audience'");
        db.update("UPDATE article_passage SET encoder = 'old' WHERE passage_id = 'gchr-support'");
        assertTrue(index.search(policyToon, "재활용", 3).isEmpty());
        assertTrue(index.search(globalToon, "역량", 3).isEmpty());
        runImport();
        assertEquals("k-dpp-audience", index.search(policyToon, "재활용", 1).getFirst().passageId());
        assertEquals("gchr-support", index.search(globalToon, "역량", 1).getFirst().passageId());
    }
}
