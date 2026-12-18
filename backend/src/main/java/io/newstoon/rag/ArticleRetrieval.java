package io.newstoon.rag;

import io.newstoon.feed.FeedService;
import io.newstoon.rag.PassageIndex.Hit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/** 현재 공개된 뉴스툰의 문답에 사용할 근거 후보를 찾는다. */
@Service
public class ArticleRetrieval {
    private static final int MAX_QUESTION_LENGTH = 300;
    private static final int MAX_HITS = 3;
    private static final double MIN_SCORE = 0.10;
    private static final double MIN_RELATIVE_SCORE = 0.70;
    private final FeedService feed;
    private final PassageIndex index;

    ArticleRetrieval(FeedService feed, PassageIndex index) {
        this.feed = feed;
        this.index = index;
    }

    static final class InvalidQuestion extends IllegalArgumentException {
        InvalidQuestion() {
            super("질문을 1~300자로 입력하세요.");
        }
    }

    /** 비공개·미등록은 Optional.empty(), 공개됐지만 관련 문단이 없으면 빈 목록이다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<List<Hit>> search(long toonId, String question) {
        if (question == null || question.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c))
                || question.codePointCount(0, question.length()) > MAX_QUESTION_LENGTH) {
            throw new InvalidQuestion();
        }
        if (!feed.isPublished(toonId)) return Optional.empty();

        var query = question.strip();
        var hits = index.search(toonId, query, MAX_HITS);
        if (hits.isEmpty()) return Optional.of(List.of());

        // 한두 글자 키워드는 긴 문단에 정확하게 있어도 코사인 점수가 낮아질 수 있다.
        double floor = query.codePointCount(0, query.length()) <= 2 ? 0 : MIN_SCORE;
        double cutoff = Math.max(floor, hits.getFirst().score() * MIN_RELATIVE_SCORE);
        return Optional.of(hits.stream().filter(hit -> hit.score() >= cutoff).toList());
    }
}
