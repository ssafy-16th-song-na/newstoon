package io.newstoon.rag;

import io.newstoon.feed.FeedService;
import io.newstoon.rag.PassageIndex.Hit;
import io.newstoon.rag.PassageMapper.ArticleContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

/** 현재 공개된 뉴스툰의 문답에 사용할 근거 후보를 찾는다. */
@Service
public class ArticleRetrieval {
    private static final int MAX_QUESTION_LENGTH = 300;
    private static final int MAX_HITS = 3;
    private static final int MAX_GMS_PASSAGES = 6;
    private static final double MIN_SCORE = 0.10;
    private static final double MIN_RELATIVE_SCORE = 0.70;
    private final FeedService feed;
    private final PassageIndex index;

    ArticleRetrieval(FeedService feed, PassageIndex index) {
        this.feed = feed;
        this.index = index;
    }

    record GmsContext(ArticleContext article, List<Hit> passages) {}

    static final class InvalidQuestion extends IllegalArgumentException {
        InvalidQuestion() {
            super("질문을 1~300자로 입력하세요.");
        }
    }

    /** 비공개·미등록은 Optional.empty(), 공개됐지만 관련 문단이 없으면 빈 목록이다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<List<Hit>> search(long toonId, String question) {
        validateQuestion(question);
        if (!feed.isPublished(toonId)) return Optional.empty();

        var query = question.strip();
        var hits = index.search(toonId, query, MAX_HITS);
        if (hits.isEmpty()) return Optional.of(List.of());

        // 한두 글자 키워드는 긴 문단에 정확하게 있어도 코사인 점수가 낮아질 수 있다.
        double floor = query.codePointCount(0, query.length()) <= 2 ? 0 : MIN_SCORE;
        double cutoff = Math.max(floor, hits.getFirst().score() * MIN_RELATIVE_SCORE);
        return Optional.of(hits.stream().filter(hit -> hit.score() >= cutoff).toList());
    }

    /** GMS 질의응답용으로 현재 공개 기사의 본문과 근거 문단을 같은 트랜잭션에서 읽는다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<GmsContext> searchForGms(long toonId, String question) {
        validateQuestion(question);
        if (!feed.isPublished(toonId)) return Optional.empty();
        var article = index.articleContext(toonId);
        if (article.isEmpty()) return Optional.empty();

        // 유사도 높은 근거를 앞세우고, 표현이 다른 자연어 질문에서도 누락되지 않게 현재 기사의 나머지 근거를 보충한다.
        var query = question.strip();
        var combined = new ArrayList<Hit>();
        var seen = new HashSet<String>();
        for (var hit : index.search(toonId, query, MAX_HITS)) {
            if (seen.add(passageKey(hit))) combined.add(hit);
        }
        if (combined.size() < MAX_GMS_PASSAGES) {
            for (var hit : index.all(toonId, MAX_GMS_PASSAGES)) {
                if (combined.size() >= MAX_GMS_PASSAGES) break;
                if (seen.add(passageKey(hit))) combined.add(hit);
            }
        }
        return Optional.of(new GmsContext(article.get(), List.copyOf(combined)));
    }

    private static void validateQuestion(String question) {
        if (question == null || question.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c))
                || question.codePointCount(0, question.length()) > MAX_QUESTION_LENGTH) {
            throw new InvalidQuestion();
        }
    }

    private static String passageKey(Hit hit) {
        return hit.documentId() + ":" + hit.passageId() + ":" + hit.partNo();
    }
}
