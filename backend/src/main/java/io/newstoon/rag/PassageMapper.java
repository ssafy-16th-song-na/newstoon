package io.newstoon.rag;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Mapper
interface PassageMapper {
    record DocumentRef(long documentId, long version, String documentKey) {}

    @Select("""
            SELECT document_id, version, document_key FROM article_document
             WHERE article_id = #{articleId}
            """)
    List<DocumentRef> documents(long articleId);

    @Delete("DELETE FROM article_passage WHERE document_id = #{documentId}")
    void delete(long documentId);

    record Part(long documentId, long documentVersion, String passageId, int partNo,
                String locator, String passageText, String features) {}

    @Insert("""
            INSERT INTO article_passage
                (document_id, document_version, passage_id, part_no, locator, passage_text, features, encoder)
            VALUES (#{part.documentId}, #{part.documentVersion}, #{part.passageId}, #{part.partNo},
                    #{part.locator}, #{part.passageText}, #{part.features}, #{encoder})
            """)
    void insert(Part part, String encoder);

    record Candidate(long documentId, long documentVersion, String passageId, int partNo,
                     String locator, String passageText, String features, String documentKey,
                     ArticleEvidence.Kind kind, String title, String publisher, String sourceUrl, LocalDate updatedOn) {}

    // 질문 추천과 답변 검색 모두 현재 기사의 유효한 색인만 사용한다.
    String CURRENT = """
              FROM newstoon n
              JOIN article a ON a.article_id = n.article_id
              JOIN article_document d ON d.article_id = a.article_id
              JOIN article_passage p ON p.document_id = d.document_id
             WHERE n.toon_id = #{toonId}
               AND d.source_revision IS NOT DISTINCT FROM a.source_revision
               AND p.document_version = d.version
               AND p.encoder = #{encoder}
            """;

    record Anchor(String sourceProvider, String sourceArticleKey, String sourceRevision,
                  String passageId, String passageText) {}

    @Select("""
            SELECT a.source_provider, a.source_article_key, a.source_revision, p.passage_id, p.passage_text
            """ + CURRENT)
    List<Anchor> anchors(long toonId, String encoder);

    @Select("""
            SELECT p.document_id, p.document_version, p.passage_id, p.part_no,
                   p.locator, p.passage_text, p.features,
                   d.document_key, d.kind, d.title, d.publisher, d.source_url, d.updated_on
            """ + CURRENT + """
             ORDER BY d.document_key, p.passage_id, p.part_no
            """)
    List<Candidate> current(long toonId, String encoder);

    record ArticleContext(String toonTitle, String toonSummary, String articleTitle, String body,
                          String publisher, String author, LocalDate publishedDate, String sourceLang) {}

    @Select("""
            SELECT n.title AS toon_title, n.summary AS toon_summary, a.title AS article_title,
                   a.body, a.publisher, a.author, a.published_date, a.source_lang
              FROM newstoon n
              JOIN article a ON a.article_id = n.article_id
             WHERE n.toon_id = #{toonId}
            """)
    Optional<ArticleContext> articleContext(long toonId);
}
