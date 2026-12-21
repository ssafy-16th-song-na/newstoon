package io.newstoon.rag;

import io.newstoon.rag.ArticleEvidence.Document;
import io.newstoon.rag.PassageMapper.Part;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class PassageIndex {
    private static final int MAX_CHARS = 512;
    private static final Pattern LINE_BREAK = Pattern.compile("\\R");
    private final PassageMapper mapper;

    PassageIndex(PassageMapper mapper) {
        this.mapper = mapper;
    }

    public record Source(String documentKey, ArticleEvidence.Kind kind, String title, String publisher,
                         String url, LocalDate updatedOn) {}

    public record Hit(long documentId, long documentVersion, String passageId, int partNo,
                      String locator, String text, double score, Source source) {}

    // EvidenceStore가 기사 행 잠금을 잡은 상태에서 이번에 제출한 문서만 교체한다.
    @Transactional(propagation = Propagation.MANDATORY)
    void replace(long articleId, List<Document> submitted) {
        var refs = mapper.documents(articleId).stream()
                .collect(Collectors.toMap(PassageMapper.DocumentRef::documentKey, Function.identity()));
        for (var doc : submitted) {
            var ref = refs.get(doc.id());
            mapper.delete(ref.documentId());
            for (var passage : doc.passages()) {
                int number = 0;
                for (var part : split(passage.text())) {
                    mapper.insert(new Part(ref.documentId(), ref.version(), passage.id(), ++number,
                            passage.locator(), part, LocalEmbedding.serialize(part)), LocalEmbedding.ENCODER);
                }
            }
        }
    }

    static List<String> split(String text) {
        var parts = new ArrayList<String>();
        for (var line : LINE_BREAK.split(text)) {
            int start = 0;
            while (start < line.length()) {
                int end = endOfPart(line, start);
                var part = line.substring(start, end).strip();
                if (!part.isEmpty()) parts.add(part);
                start = end;
            }
        }
        return parts;
    }

    // UTF-16 대리쌍을 자르지 않는다. 긴 문단은 가능하면 후반부의 띄어쓰기에서 끊는다.
    private static int endOfPart(String text, int start) {
        int end = start;
        int boundary = -1;
        for (int n = 0; n < MAX_CHARS && end < text.length(); n++) {
            int codePoint = text.codePointAt(end);
            end += Character.charCount(codePoint);
            if (n >= MAX_CHARS / 2 && Character.isWhitespace(codePoint)) boundary = end;
        }
        return end < text.length() && boundary > start ? boundary : end;
    }

    /** 현재 뉴스툰의 문단 후보만 점수순으로 반환한다. 답변 가능 여부 판단은 호출자가 담당한다. */
    public List<Hit> search(long toonId, String question, int limit) {
        if (limit < 1) throw new IllegalArgumentException("검색할 문단 수는 양수여야 합니다.");
        var query = LocalEmbedding.encode(question);
        if (query.isEmpty()) return List.of();
        return mapper.current(toonId, LocalEmbedding.ENCODER).stream()
                .map(p -> toHit(p, LocalEmbedding.cosine(query, p.features())))
                .filter(hit -> hit.score() > 0)
                .sorted(Comparator.comparingDouble(Hit::score).reversed())
                .limit(limit)
                .toList();
    }

    /** 현재 뉴스툰에 연결된 유효 근거 문단을 순서대로 최대 limit건까지 반환한다. */
    List<Hit> all(long toonId, int limit) {
        if (limit < 1) throw new IllegalArgumentException("문단 수는 양수여야 합니다.");
        return mapper.current(toonId, LocalEmbedding.ENCODER).stream()
                .limit(limit)
                .map(p -> toHit(p, 0.0))
                .toList();
    }

    Optional<PassageMapper.ArticleContext> articleContext(long toonId) {
        return mapper.articleContext(toonId);
    }

    private static Hit toHit(PassageMapper.Candidate p, double score) {
        return new Hit(p.documentId(), p.documentVersion(), p.passageId(), p.partNo(),
                p.locator(), p.passageText(), score,
                new Source(p.documentKey(), p.kind(), p.title(), p.publisher(), p.sourceUrl(), p.updatedOn()));
    }
}
