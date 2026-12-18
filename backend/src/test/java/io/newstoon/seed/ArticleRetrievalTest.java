package io.newstoon.seed;

import io.newstoon.rag.ArticleEvidence.Kind;
import io.newstoon.rag.ArticleRetrieval;
import io.newstoon.rag.PassageIndex.Hit;
import io.newstoon.rag.PassageIndex.Source;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static io.newstoon.seed.SeedExample.resource;
import static org.junit.jupiter.api.Assertions.*;

class ArticleRetrievalTest extends EvidenceFixture {
    private ArticleRetrieval retrieval;

    @BeforeEach
    void setupRetrieval() {
        retrieval = app.getBean(ArticleRetrieval.class);
    }

    private List<Hit> search(long toonId, String question) {
        return retrieval.search(toonId, question).orElseThrow();
    }

    @Test
    void returnsPassagesAndRealSourcesForTheCurrentToonOnly() throws IOException {
        runImport();
        int verified = 0;
        for (var item : resource("/contracts/rag/questions.json").path("cases")) {
            if ("INSUFFICIENT".equals(item.path("type").asString())) continue; // 답변 판단은 #27에서 한다.
            boolean domestic = "102".equals(item.path("exampleToonId").asString());
            var hits = search(domestic ? policyToon : globalToon, item.path("question").asString());
            var expected = item.path("evidenceIds").valueStream().map(id -> id.asString()).toList();
            assertEquals(expected.size(), hits.size(), item.path("id").asString());
            assertEquals(Set.copyOf(expected), hits.stream().map(Hit::passageId).collect(Collectors.toSet()));
            var docs = data.at(domestic ? "/articles/0/documents" : "/articles/1/documents");
            for (var hit : hits) {
                var doc = docs.valueStream().filter(d -> d.path("passages").valueStream()
                        .anyMatch(p -> p.path("id").asString().equals(hit.passageId()))).findFirst().orElseThrow();
                var passage = doc.path("passages").valueStream()
                        .filter(p -> p.path("id").asString().equals(hit.passageId())).findFirst().orElseThrow();
                assertEquals(passage.path("text").asString(), hit.text());
                assertEquals(passage.path("locator").asString(), hit.locator());
                assertEquals(new Source(doc.path("id").asString(), Kind.valueOf(doc.path("kind").asString()),
                        doc.path("title").asString(), doc.path("publisher").asString(),
                        doc.path("url").asString(), LocalDate.parse(doc.path("updatedOn").asString())), hit.source());
            }
            verified++;
        }
        assertEquals(8, verified);
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM ai_usage", Integer.class));
        assertEquals(0L, db.queryForObject("SELECT SUM(view_count) FROM newstoon", Long.class));
    }

    @Test
    void separatesIdenticalKeysAndSimilarTextEvenWhenAnotherArticleMatchesBetter() throws IOException {
        node("/articles/0/documents/1/passages/0").put("text", "긴급 지원 대상은 국내 수리 업체입니다.");
        node("/articles/1/documents/1").put("id", "eu-dpp");
        node("/articles/1/documents/1/passages/0").put("id", "eu-dpp-scan")
                .put("text", "긴급 지원 대상은 해외 인권 활동가입니다.");
        runImport();
        db.update("UPDATE newstoon SET generation_source = 'GMS' WHERE toon_id = ?", globalToon);
        var query = "긴급 지원 대상은 해외 인권 활동가입니다.";
        var domestic = search(policyToon, query);
        var global = search(globalToon, query);
        assertEquals(1, domestic.size());
        assertEquals(1, global.size());
        var local = domestic.getFirst();
        var foreign = global.getFirst();
        assertTrue(foreign.score() > local.score());
        assertEquals(local.passageId(), foreign.passageId());
        assertEquals(local.source().documentKey(), foreign.source().documentKey());
        assertNotEquals(local.documentId(), foreign.documentId());
        assertEquals("긴급 지원 대상은 국내 수리 업체입니다.", local.text());
        assertEquals("European Commission", local.source().publisher());
        assertEquals(data.at("/articles/0/documents/1/url").asString(), local.source().url());
        assertEquals(query, foreign.text());
        assertEquals("Gulf Centre for Human Rights", foreign.source().publisher());
        assertEquals("https://www.gc4hr.org/our-purpose/", foreign.source().url());
        assertEquals(domestic, search(policyToon, query));
    }

    @Test
    void distinguishesMissingEvidenceFromUnpublishedToons() throws IOException {
        assertTrue(search(policyToon, "스캔").isEmpty());
        assertTrue(retrieval.search(policyId, "스캔").isEmpty());
        runImport();
        assertFalse(search(policyToon, "스캔").isEmpty());
        db.update("UPDATE newstoon SET generation_source = 'LOCAL' WHERE toon_id = ?", policyToon);
        assertTrue(retrieval.search(policyToon, "스캔").isEmpty());
        db.update("UPDATE newstoon SET storyboard_json = NULL WHERE toon_id = ?", globalToon);
        assertTrue(retrieval.search(globalToon, "걸프").isEmpty());
    }

    @Test
    void excludesAnIncompletePublication() throws IOException {
        runImport();
        assertFalse(search(policyToon, "스캔").isEmpty());
        db.update("DELETE FROM newstoon_cut WHERE toon_id = ? AND cut_order = 4", policyToon);
        assertTrue(retrieval.search(policyToon, "스캔").isEmpty());
    }

    @Test
    void switchesSourceAndPassageTogetherAndExcludesOldRevisions() throws IOException {
        runImport();
        var before = search(policyToon, "키오스크").getFirst();
        node("/articles/0/documents/1").put("title", "개정된 안내").put("url", "https://example.org/revised")
                .put("publisher", "자료실").put("updatedOn", "2026-12-19");
        node("/articles/0/documents/1/passages/1").put("text", "음성 안내가 추가됐습니다.").put("locator", "개정 2절");
        runImport();
        assertTrue(search(policyToon, "키오스크").isEmpty());
        var after = search(policyToon, "음성 안내").getFirst();
        assertEquals(before.documentId(), after.documentId());
        assertEquals(2, after.documentVersion());
        assertEquals("개정 2절", after.locator());
        assertEquals(new Source("eu-dpp", Kind.SUPPLEMENT, "개정된 안내", "자료실",
                "https://example.org/revised", LocalDate.of(2026, 12, 19)), after.source());
        db.update("UPDATE article SET source_revision = '15' WHERE article_id = ?", policyId);
        assertTrue(search(policyToon, "음성 안내").isEmpty());
    }

    @Test
    void checksQuestionLengthInUnicodeCodePointsAndBoundsTiedResults() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> retrieval.search(policyToon, null));
        assertThrows(IllegalArgumentException.class, () -> retrieval.search(policyToon, " \t "));
        assertThrows(IllegalArgumentException.class, () -> retrieval.search(policyToon, "가".repeat(301)));
        assertTrue(search(policyToon, "😀".repeat(300)).isEmpty());
        node("/articles/0/documents/1/passages/0").put("text", "지원 금액\n지원 기간\n지원 대상\n지원 방법");
        runImport();
        assertEquals(List.of(1, 2, 3), search(policyToon, "지원").stream().map(Hit::partNo).toList());
    }
}
