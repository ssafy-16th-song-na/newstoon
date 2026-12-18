package io.newstoon.rag;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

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

    // 다른 기사에 같은 문단 ID가 있어도 인용 정보는 문단이 속한 문서에서만 읽는다.
    @Select("""
            SELECT p.document_id, p.document_version, p.passage_id, p.part_no,
                   p.locator, p.passage_text, p.features,
                   d.document_key, d.kind, d.title, d.publisher, d.source_url, d.updated_on
              FROM newstoon n
              JOIN article a ON a.article_id = n.article_id
              JOIN article_document d ON d.article_id = a.article_id
              JOIN article_passage p ON p.document_id = d.document_id
             WHERE n.toon_id = #{toonId}
               AND d.source_revision IS NOT DISTINCT FROM a.source_revision
               AND p.document_version = d.version
               AND p.encoder = #{encoder}
             ORDER BY d.document_key, p.passage_id, p.part_no
            """)
    List<Candidate> current(long toonId, String encoder);
}
