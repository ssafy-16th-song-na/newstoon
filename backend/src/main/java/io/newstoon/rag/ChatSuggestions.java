package io.newstoon.rag;

import io.newstoon.feed.FeedService;
import io.newstoon.rag.EvidenceImporter.SourceKey;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class ChatSuggestions {
    record Question(String passageId, String anchor, String question) {}
    record Entry(String sourceProvider, String sourceArticleKey, String sourceRevision, List<Question> questions) {}
    record Result(String toonId, List<String> questions) {}

    private final FeedService feed;
    private final PassageMapper passages;
    private final Map<SourceKey, List<Question>> catalog;

    ChatSuggestions(FeedService feed, PassageMapper passages) throws IOException {
        this.feed = feed;
        this.passages = passages;
        try (var stream = new ClassPathResource("chat-suggestions.json").getInputStream()) {
            var entries = JsonMapper.builder().build().readValue(stream, Entry[].class);
            catalog = Arrays.stream(entries).collect(Collectors.toUnmodifiableMap(
                    e -> new SourceKey(e.sourceProvider(), e.sourceArticleKey(), e.sourceRevision()), Entry::questions));
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<Result> find(long toonId) {
        if (!feed.isPublished(toonId)) return Optional.empty();
        var current = passages.anchors(toonId, LocalEmbedding.ENCODER);
        var id = Long.toString(toonId);
        if (current.isEmpty()) return Optional.of(new Result(id, List.of()));

        var article = current.getFirst();
        var key = new SourceKey(article.sourceProvider(), article.sourceArticleKey(), article.sourceRevision());
        // 같은 ID의 문단이 수정되어 검수한 답의 근거가 사라졌다면 해당 질문만 제외한다.
        var questions = catalog.getOrDefault(key, List.of()).stream()
                .filter(q -> current.stream().anyMatch(p -> p.passageId().equals(q.passageId())
                        && p.passageText().contains(q.anchor())))
                .map(Question::question)
                .distinct()
                .toList();
        return Optional.of(new Result(id, questions));
    }
}
