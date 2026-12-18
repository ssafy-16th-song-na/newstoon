package io.newstoon.rag;

import io.newstoon.rag.ArticleEvidence.Document;
import io.newstoon.rag.ArticleEvidence.Kind;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Mapper
interface EvidenceMapper {
    record Source(String sourceProvider, String sourceArticleKey, String sourceRevision, String sourceUrl,
                  String title, String publisher, String author, LocalDate publishedDate, String sourceLang,
                  String licenseCode, String licenseUrl) {}

    // 자료 등록과 기사 정정이 동시에 시작되면 기사 행에서 순서를 정한다.
    @Select("""
            SELECT source_provider, source_article_key, source_revision, source_url,
                   title, publisher, author, published_date, source_lang, license_code, license_url
              FROM article a
             WHERE a.article_id = #{articleId}
               AND EXISTS (SELECT 1 FROM newstoon n WHERE n.article_id = a.article_id)
             FOR UPDATE
            """)
    Optional<Source> lockArticle(long articleId);

    record Row(long documentId, long articleId, String sourceRevision, long version, String documentKey,
               Kind kind, String title, String publisher, String sourceUrl, LocalDate updatedOn, String detailsJson) {}

    String COLUMNS = """
            SELECT d.document_id, d.article_id, d.source_revision, d.version, d.document_key,
                   d.kind, d.title, d.publisher, d.source_url, d.updated_on, d.details_json
              FROM article_document d
            """;

    @Select(COLUMNS + " WHERE d.article_id = #{articleId}")
    List<Row> forArticle(long articleId);

    @Select(COLUMNS + """
              JOIN article a ON a.article_id = d.article_id
              JOIN newstoon n ON n.article_id = a.article_id
             WHERE n.toon_id = #{toonId}
               AND d.source_revision IS NOT DISTINCT FROM a.source_revision
             ORDER BY d.kind, d.document_key
            """)
    List<Row> forToon(long toonId);

    @Insert("""
            INSERT INTO article_document
                (article_id, source_revision, document_key, kind, title, publisher, source_url, updated_on, details_json)
            VALUES (#{articleId}, #{revision}, #{doc.id}, #{doc.kind}, #{doc.title}, #{doc.publisher},
                    #{doc.url}, #{doc.updatedOn}, #{details})
            """)
    int insert(long articleId, String revision, Document doc, String details);

    @Update("""
            UPDATE article_document
               SET source_revision = #{revision}, title = #{doc.title}, publisher = #{doc.publisher},
                   source_url = #{doc.url}, updated_on = #{doc.updatedOn}, details_json = #{details},
                   version = version + 1
             WHERE document_id = #{previous.documentId} AND version = #{previous.version}
            """)
    int update(Row previous, String revision, Document doc, String details);
}
