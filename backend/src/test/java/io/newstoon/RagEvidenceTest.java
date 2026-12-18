package io.newstoon;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RagEvidenceTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static JsonNode read(String path) throws IOException {
        try (var input = RagEvidenceTest.class.getResourceAsStream("/contracts/" + path + ".json")) {
            return JSON.readTree(Objects.requireNonNull(input, path));
        }
    }

    @ParameterizedTest
    @CsvSource({
            "policy-briefing, 148977599, 14",
            "global-voices, https://globalvoices.org/?p=861534,"
    })
    void originalMatchesFeedDetailAndCollectedKey(String fixture, String key, String revision) throws IOException {
        var detail = read("examples/" + fixture);
        var source = detail.get("source");
        var article = read("rag/evidence").get("articles").valueStream()
                .filter(a -> detail.get("id").equals(a.get("exampleToonId"))).findFirst().orElseThrow();
        assertEquals(source.get("sourceProvider"), article.get("sourceProvider"));
        assertEquals(key, article.get("sourceArticleKey").asString());
        assertEquals(JSON.valueToTree(revision), article.get("sourceRevision"));
        var original = article.get("documents").valueStream()
                .filter(doc -> "ARTICLE".equals(doc.get("kind").asString())).findFirst().orElseThrow();
        for (String field : List.of("title", "publisher", "author", "publishedDate", "language", "url", "license")) {
            assertEquals(source.get(field), original.get(field), field);
        }
    }

    @Test
    void eachArticleHasDistinctCitablePassages() throws IOException {
        var evidence = read("rag/evidence");
        assertEquals(1, evidence.get("schemaVersion").asInt());
        var toonIds = new HashSet<String>();
        var ids = new HashSet<String>();
        for (var article : evidence.get("articles")) {
            assertTrue(toonIds.add(article.get("exampleToonId").asString()));
            var urls = new HashSet<URI>();
            var texts = new HashSet<String>();
            var kinds = new HashSet<String>();
            for (var document : article.get("documents")) {
                assertTrue(ids.add(document.get("id").asString()));
                var kind = document.get("kind").asString();
                if ("ARTICLE".equals(kind)) assertFalse(kinds.contains(kind));
                kinds.add(kind);
                var url = URI.create(document.get("url").asString());
                assertEquals("https", url.getScheme());
                assertNotNull(url.getHost());
                assertTrue(urls.add(url), url.toString());
                for (String field : List.of("title", "publisher", "language")) {
                    assertFalse(document.get(field).asString().isBlank(), field);
                }
                LocalDate.parse(document.get("updatedOn").asString());
                assertFalse(document.get("passages").isEmpty());
                for (var passage : document.get("passages")) {
                    var id = passage.get("id").asString();
                    assertTrue(ids.add(id), id);
                    assertFalse(passage.get("locator").asString().isBlank(), id);
                    var text = passage.get("text").asString();
                    assertFalse(text.isBlank(), id);
                    assertTrue(texts.add(text), id);
                }
            }
            assertEquals(Set.of("ARTICLE", "SUPPLEMENT"), kinds);
        }
        assertEquals(Set.of("101", "102"), toonIds);
    }

    private record Question(String id, String exampleToonId, String type, String question,
                            String expectedAnswer, List<String> evidenceIds) {}

    @Test
    void questionsCiteOnlyTheCurrentArticleAndCoverAbstention() throws IOException {
        var fixtures = read("rag/questions");
        assertEquals(1, fixtures.get("schemaVersion").asInt());
        var cases = List.of(JSON.treeToValue(fixtures.get("cases"), Question[].class));
        var required = Map.of(
                "ARTICLE", Set.of("ARTICLE"),
                "SUPPLEMENT", Set.of("SUPPLEMENT"),
                "COMBINED", Set.of("ARTICLE", "SUPPLEMENT"),
                "INSUFFICIENT", Set.<String>of(),
                "CROSS_ARTICLE", Set.<String>of());
        var ids = new HashSet<String>();
        for (var article : read("rag/evidence").get("articles")) {
            var toonId = article.get("exampleToonId").asString();
            var passages = new HashMap<String, String>();
            for (var document : article.get("documents")) {
                for (var p : document.get("passages")) {
                    passages.put(p.get("id").asString(), document.get("kind").asString());
                }
            }
            var types = new HashSet<String>();
            var questions = new HashSet<String>();
            for (var q : cases) {
                if (!toonId.equals(q.exampleToonId())) continue;
                assertTrue(ids.add(q.id()), q.id());
                assertTrue(questions.add(q.question()), q.id());
                assertFalse(q.question().isBlank() || q.expectedAnswer().isBlank(), q.id());
                assertTrue(q.question().codePointCount(0, q.question().length()) <= 300, q.id());
                types.add(q.type());
                var kinds = new HashSet<String>();
                for (var id : q.evidenceIds()) {
                    assertTrue(passages.containsKey(id), q.id() + " -> " + id);
                    kinds.add(passages.get(id));
                }
                assertEquals(required.get(q.type()), kinds, q.id());
                if ("CROSS_ARTICLE".equals(q.type())) {
                    // 다른 기사에서는 같은 질문에 근거가 있어야 검색 범위 이탈을 검출할 수 있다.
                    assertTrue(cases.stream().anyMatch(other -> !toonId.equals(other.exampleToonId())
                            && q.question().equals(other.question()) && !other.evidenceIds().isEmpty()), q.id());
                }
            }
            assertEquals(required.keySet(), types, toonId);
        }
        assertEquals(cases.size(), ids.size(), "연결되지 않은 질문");
    }
}
