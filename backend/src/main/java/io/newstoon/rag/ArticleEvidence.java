package io.newstoon.rag;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.net.URI;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;

/** #23 자료 한 묶음. 피드 예시 번호는 DB 식별자로 사용하지 않는다. */
@JsonIgnoreProperties("exampleToonId")
public record ArticleEvidence(String sourceProvider, String sourceArticleKey, String sourceRevision,
                              List<Document> documents) {
    public ArticleEvidence {
        requireText(sourceArticleKey, 2048);
        boolean policy = "POLICY_BRIEFING".equals(sourceProvider);
        boolean global = "GLOBAL_VOICES".equals(sourceProvider);
        if (!(policy && sourceArticleKey.matches("[0-9]+") && sourceRevision != null
                && sourceRevision.matches("[1-9][0-9]{0,99}") || global && sourceRevision == null)) {
            throw new IllegalArgumentException("공급원과 기사 키, 수정 차수를 확인하세요.");
        }
        documents = checkedDocuments(documents);
    }

    static List<Document> checkedDocuments(List<Document> documents) {
        if (documents == null || documents.isEmpty()) {
            throw new IllegalArgumentException("등록할 자료가 없습니다.");
        }
        documents = List.copyOf(documents);
        var keys = new HashSet<String>();
        var urls = new HashSet<String>();
        for (var document : documents) {
            if (!keys.add(document.id()) || !urls.add(document.url())) {
                throw new IllegalArgumentException("한 기사에 자료 키 또는 원문 링크가 중복됩니다.");
            }
        }
        return documents;
    }

    public enum Kind { ARTICLE, SUPPLEMENT }

    public record License(String code, String url) {
        public License {
            requireText(code, 32);
            requireLink(url);
        }
    }

    public record Passage(String id, String locator, String text) {
        public Passage {
            requireText(id, 128);
            requireText(locator, 1024);
            if (text == null || text.isBlank()) throw new IllegalArgumentException("근거 문단이 비어 있습니다.");
        }
    }

    public record Document(String id, Kind kind, String title, String publisher, String author,
                           LocalDate publishedDate, String language, String url, License license,
                           LocalDate updatedOn, List<Passage> passages) {
        public Document {
            requireText(id, 128);
            requireText(title, 1024);
            requireText(publisher, 255);
            if (author != null) requireText(author, 255);
            requireText(language, 2);
            requireLink(url);
            if (kind == null || updatedOn == null || passages == null || passages.isEmpty()) {
                throw new IllegalArgumentException("자료 구분, 갱신일과 근거 문단이 필요합니다.");
            }
            passages = List.copyOf(passages);
        }

        boolean extendsDocument(Document previous) {
            return passages.containsAll(previous.passages)
                    && previous.equals(new Document(id, kind, title, publisher, author, publishedDate,
                            language, url, license, updatedOn, previous.passages));
        }
    }

    private static void requireText(String value, int limit) {
        if (value == null || value.isBlank() || !value.equals(value.strip()) || value.length() > limit
                || value.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("자료의 필수 항목과 길이를 확인하세요.");
        }
    }

    private static void requireLink(String url) {
        requireText(url, 2048);
        var uri = URI.create(url);
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null) {
            throw new IllegalArgumentException("자료 링크는 HTTPS 주소여야 합니다.");
        }
    }
}
