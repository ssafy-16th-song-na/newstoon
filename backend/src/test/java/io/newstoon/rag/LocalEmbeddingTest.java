package io.newstoon.rag;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class LocalEmbeddingTest {
    @Test
    void normalizesWordsAndStoresEachFeatureOnce() {
        assertEquals("ab abc bc", LocalEmbedding.serialize("ＡＢＣ abc"));
        assertEquals(Set.of("키오", "오스", "스크", "키오스", "오스크"), LocalEmbedding.encode("키오스크"));
        assertEquals(1.0, LocalEmbedding.cosine(LocalEmbedding.encode("gchr"), LocalEmbedding.serialize("GCHR")));
    }

    @Test
    void splitsAtWhitespaceWhenAWordWouldBeCut() {
        var first = "가".repeat(500);
        var second = "단어".repeat(10);
        assertEquals(List.of(first, second), PassageIndex.split(first + " " + second));
    }

    @Test
    void computesBinaryCosineWithoutCountingEmptyOrUnrelatedText() {
        var query = LocalEmbedding.encode("긴급 지원");
        assertEquals(0.5, LocalEmbedding.cosine(query, LocalEmbedding.serialize("긴급 구조")));
        assertEquals(0.0, LocalEmbedding.cosine(query, LocalEmbedding.serialize("수명")));
        assertEquals(0.0, LocalEmbedding.cosine(query, LocalEmbedding.serialize("?!")));
        assertEquals(0.0, LocalEmbedding.cosine(Set.of(), LocalEmbedding.serialize("긴급")));
    }
}
