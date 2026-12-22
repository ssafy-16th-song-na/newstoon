package io.newstoon.rag;

import io.newstoon.rag.ArticleEvidence.*;
import io.newstoon.rag.EvidenceMapper.Row;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

@Service
public class EvidenceStore {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final EvidenceMapper mapper;
    private final PassageIndex index;

    EvidenceStore(EvidenceMapper mapper, PassageIndex index) {
        this.mapper = mapper;
        this.index = index;
    }

    public record Stored(long documentId, long articleId, String sourceRevision, long version, Document document) {}

    public record Changes(int inserted, int updated, int unchanged) {
        public Changes plus(Changes other) {
            return new Changes(inserted + other.inserted, updated + other.updated, unchanged + other.unchanged);
        }
    }

    // 검색과 인용에 쓰는 메타데이터는 열로, 나머지 원본 정보와 문단 순서는 JSON으로 보존한다.
    private record Details(String author, LocalDate publishedDate, String language, License license,
                           List<Passage> passages) {}

    public List<Stored> findByToonId(long toonId) {
        return mapper.forToon(toonId).stream().map(row ->
                new Stored(row.documentId(), row.articleId(), row.sourceRevision(), row.version(), document(row))
        ).toList();
    }

    private static Document document(Row row) {
        var details = JSON.readValue(row.detailsJson(), Details.class);
        return new Document(row.documentKey(), row.kind(), row.title(), row.publisher(), details.author(),
                details.publishedDate(), details.language(), row.sourceUrl(), details.license(), row.updatedOn(),
                details.passages());
    }

    @Transactional
    public Changes save(long articleId, ArticleEvidence evidence) {
        var source = mapper.lockArticle(articleId)
                .orElseThrow(() -> new IllegalArgumentException("뉴스툰과 연결된 기사 ID를 확인하세요."));
        if (!source.sourceProvider().equals(evidence.sourceProvider())
                || !source.sourceArticleKey().equals(evidence.sourceArticleKey())
                || !Objects.equals(source.sourceRevision(), evidence.sourceRevision())) {
            throw new IllegalArgumentException("등록된 기사의 공급원, 수집 키 또는 수정 차수가 다릅니다.");
        }

        return saveDocuments(articleId, source, evidence.documents(), false);
    }

    /** 사전 제작본은 DB에 등록된 출처를 사용하고, 기존 근거 문단을 교체하지 않는다. */
    @Transactional
    public Changes supplement(long articleId, List<Document> documents) {
        var source = mapper.lockArticle(articleId).orElseThrow();
        return saveDocuments(articleId, source, ArticleEvidence.checkedDocuments(documents), true);
    }

    private Changes saveDocuments(long articleId, EvidenceMapper.Source source, List<Document> documents,
                                  boolean supplementOnly) {
        var previous = new HashMap<String, Row>();
        var current = new HashMap<String, Document>();
        for (var row : mapper.forArticle(articleId)) {
            previous.put(row.documentKey(), row);
            if (Objects.equals(source.sourceRevision(), row.sourceRevision())) {
                current.put(row.documentKey(), document(row));
            }
        }
        var changes = new ArrayList<Document>();
        for (var doc : documents) {
            var old = previous.get(doc.id());
            if (old != null && (old.kind() != doc.kind() || doc.updatedOn().isBefore(old.updatedOn()))) {
                throw new IllegalArgumentException("자료 구분을 변경하거나 갱신일을 되돌릴 수 없습니다.");
            }
            var existing = current.put(doc.id(), doc);
            if (supplementOnly && old != null && (existing == null || !doc.extendsDocument(existing))) {
                throw new IllegalArgumentException("기존 문서와 충돌합니다. " + doc.id());
            }
            if (!doc.equals(existing)) changes.add(doc);
        }
        validateLinks(source, current.values());

        int inserted = 0;
        for (var doc : changes) {
            var old = previous.get(doc.id());
            var details = JSON.writeValueAsString(new Details(doc.author(), doc.publishedDate(),
                    doc.language(), doc.license(), doc.passages()));
            if (old == null) {
                mapper.insert(articleId, source.sourceRevision(), doc, details);
                inserted++;
            } else if (mapper.update(old, source.sourceRevision(), doc, details) != 1) {
                throw new IllegalStateException("자료가 이미 변경됐습니다.");
            }
        }
        // 기존 DB도 같은 파일을 다시 등록하면 자료 버전을 올리지 않고 색인을 채운다.
        index.replace(articleId, supplementOnly ? changes : documents);
        return new Changes(inserted, changes.size() - inserted, documents.size() - changes.size());
    }

    private static void validateLinks(EvidenceMapper.Source source, Collection<Document> documents) {
        var urls = new HashSet<String>();
        var passages = new HashSet<String>();
        boolean policy = "POLICY_BRIEFING".equals(source.sourceProvider());
        String original = policy ? "https://www.korea.kr/news/policyNewsView.do?newsId=" + source.sourceArticleKey()
                : source.sourceUrl();
        for (var doc : documents) {
            // 정책브리핑 API는 같은 주소 뒤에 &call_from=openData를 붙이기도 한다.
            boolean article = original.equals(doc.url()) || policy && doc.url().startsWith(original + "&");
            if (article != (doc.kind() == Kind.ARTICLE) || !urls.add(article ? original : doc.url())) {
                throw new IllegalArgumentException("원문과 추가 자료의 링크를 확인하세요.");
            }
            if (article && !(source.title().equals(doc.title()) && source.publisher().equals(doc.publisher())
                    && Objects.equals(source.author(), doc.author()) && source.publishedDate().equals(doc.publishedDate())
                    && source.sourceLang().equals(doc.language())
                    && new License(source.licenseCode(), source.licenseUrl()).equals(doc.license()))) {
                throw new IllegalArgumentException("원문 출처가 등록된 기사와 다릅니다.");
            }
            for (var passage : doc.passages()) {
                if (!passages.add(passage.id())) {
                    throw new IllegalArgumentException("한 기사 안에서 근거 문단 ID가 중복됩니다.");
                }
            }
        }
    }
}
