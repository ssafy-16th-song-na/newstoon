package io.newstoon.rag;

import io.newstoon.ai.GmsChatClient;
import io.newstoon.rag.PassageIndex.Hit;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public final class ChatService {
    @FunctionalInterface
    public interface Answerer {
        Optional<String> answer(String question, List<Hit> evidence);
    }

    record Citation(int number, String passageId, int partNo, String locator, ArticleEvidence.Kind kind,
                    String title, String publisher, String url, LocalDate updatedOn) {}

    record Reply(String toonId, String status, String answerType, String answer, List<Citation> citations) {}

    private final ArticleRetrieval retrieval;
    private final Answerer answerer;
    private final GmsChatClient gmsClient;
    private final GmsChatAnswerer gmsAnswerer;

    ChatService(ArticleRetrieval retrieval, Answerer answerer, GmsChatClient gmsClient, GmsChatAnswerer gmsAnswerer) {
        this.retrieval = retrieval;
        this.answerer = answerer;
        this.gmsClient = gmsClient;
        this.gmsAnswerer = gmsAnswerer;
    }

    boolean usesGms() {
        return gmsClient.isEnabled();
    }

    Optional<Reply> ask(long toonId, String question) {
        if (usesGms()) {
            return retrieval.searchForGms(toonId, question)
                    .map(context -> gmsAnswerer.answer(toonId, question, context));
        }
        return retrieval.search(toonId, question).map(hits -> {
            var answer = hits.isEmpty() ? Optional.<String>empty() : answerer.answer(question, hits);
            if (answer.isEmpty()) {
                return new Reply(Long.toString(toonId), "INSUFFICIENT_EVIDENCE", "LOCAL",
                        "현재 기사와 연결된 자료만으로는 질문에 답하기 어렵습니다.", List.of());
            }

            // 답변의 인용 번호와 같은 순서로, 검색한 문서에서만 출처를 구성한다.
            var citations = new ArrayList<Citation>();
            for (var hit : hits) {
                var source = hit.source();
                citations.add(new Citation(citations.size() + 1, hit.passageId(), hit.partNo(), hit.locator(),
                        source.kind(), source.title(), source.publisher(), source.url(), source.updatedOn()));
            }
            return new Reply(Long.toString(toonId), "ANSWERED", "LOCAL", answer.get(), List.copyOf(citations));
        });
    }
}
