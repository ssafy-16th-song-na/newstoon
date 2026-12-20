package io.newstoon.seed;

import com.sun.net.httpserver.HttpServer;
import io.newstoon.rag.ArticleEvidence;
import io.newstoon.rag.ChatService;
import io.newstoon.rag.EvidenceStore;
import io.newstoon.rag.EvidenceStore.Changes;
import io.newstoon.rag.PassageIndex;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;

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

class EvidenceStoreTest extends EvidenceFixture {
    @Test
    void demoCatalogHasTwentyDistinctSourcesAndLocatableEvidence() throws IOException {
        var catalog = resource("/contracts/rag/demo-evidence.json");
        assertEquals(1, catalog.path("schemaVersion").asInt());
        var sources = new HashSet<String>();
        var passages = new HashSet<String>();
        int domestic = 0;
        for (var item : catalog.path("articles")) {
            var article = JSON.treeToValue(item, ArticleEvidence.class);
            assertTrue(sources.add(article.sourceArticleKey()));
            if ("POLICY_BRIEFING".equals(article.sourceProvider())) domestic++;
            var docs = article.documents();
            assertEquals(1, docs.stream().filter(d -> d.kind() == ArticleEvidence.Kind.ARTICLE).count());
            assertTrue(docs.size() >= 2 && docs.size() <= 3);
            for (var doc : docs) {
                assertNotNull(doc.license(), doc.id());
                for (var passage : doc.passages()) {
                    assertTrue(passages.add(passage.id()), passage.id());
                    assertFalse(passage.locator().isBlank());
                }
            }
        }
        assertEquals(20, sources.size());
        assertEquals(19, domestic);
    }

    @Test
    void distinguishesCapacityFromCostAndRejectsMissingAge() throws IOException {
        node("/articles/0/documents/0/passages/0").put("text", "햇빛소득마을의 설비용량 기준은 1메가와트 이하다.");
        node("/articles/0/documents/1/passages/0").put("text", "공공임대용 농지 공급 대상자는 청년 등 7500명이다.");
        runImport();
        var model = app.getBean(ChatService.Answerer.class);
        var power = index.search(policyToon, "설비용량", 1);
        assertTrue(model.answer("햇빛소득마을의 설비용량은 얼마인가요?", power).isPresent());
        assertTrue(model.answer("햇빛소득마을의 설비용량 확대 비용은?", power).isEmpty());
        var farmers = index.search(policyToon, "공공임대용 농지", 1);
        assertTrue(model.answer("공공임대용 농지 공급 대상자는 몇 명인가요?", farmers).isPresent());
        assertTrue(model.answer("공공임대용 농지 공급 대상자의 평균 나이는?", farmers).isEmpty());
    }

    @Test
    void seedSidecarRestoresMissingIndexWithoutDuplicatingDocuments() throws IOException {
        var root = temp.resolve("seed");
        var seed = app.getBean(SeedImporter.class);
        assertNull(seed.run(root).documents());
        Files.write(root.resolve("evidence.json"), JSON.writeValueAsBytes(data));
        assertEquals(new Changes(4, 0, 0), seed.run(root).documents());
        assertEquals(6, db.update("DELETE FROM article_passage"));
        var repeat = seed.run(root);
        assertEquals(2, repeat.count(SeedImporter.Status.SKIPPED));
        assertEquals(new Changes(0, 0, 4), repeat.documents());
        assertEquals(6, db.queryForObject("SELECT COUNT(*) FROM article_passage", Integer.class));
    }

    @Test
    void rejectsPartialOrStaleSidecarBeforeChangingExistingDocuments() throws IOException {
        var root = temp.resolve("seed");
        var seed = app.getBean(SeedImporter.class);
        runImport();
        var before = store.findByToonId(policyToon);
        node("/articles/0/documents/0/passages/0").put("text", "잘못된 변경");
        node("/articles/1").put("sourceArticleKey", "wrong");
        Files.write(root.resolve("evidence.json"), JSON.writeValueAsBytes(data));
        assertThrows(IllegalArgumentException.class, () -> seed.run(root));
        node("/articles/1").put("sourceArticleKey", "https://globalvoices.org/?p=861534");
        node("/articles/0").put("sourceRevision", "13");
        Files.write(root.resolve("evidence.json"), JSON.writeValueAsBytes(data));
        assertThrows(IllegalArgumentException.class, () -> seed.run(root));
        node("/articles/0").put("sourceRevision", "14");
        data.withArray("articles").remove(1);
        Files.write(root.resolve("evidence.json"), JSON.writeValueAsBytes(data));
        assertThrows(IllegalArgumentException.class, () -> seed.run(root));
        assertEquals(before, store.findByToonId(policyToon));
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
