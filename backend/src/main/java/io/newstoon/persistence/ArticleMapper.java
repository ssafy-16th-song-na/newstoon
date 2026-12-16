package io.newstoon.persistence;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Optional;

@Mapper
public interface ArticleMapper {
    @Insert("""
            INSERT INTO article (source_provider, source_article_key, source_revision, source_lang,
                                 title, body, publisher, author, published_date, source_url, license_code, license_url)
            VALUES (#{sourceProvider}, #{sourceArticleKey}, #{sourceRevision}, #{sourceLang},
                    #{title}, #{body}, #{publisher}, #{author}, #{publishedDate}, #{sourceUrl}, #{licenseCode}, #{licenseUrl})
            """)
    int insert(Article article);

    // 판정 이후 다른 실행이 먼저 정정했다면 그 게시본을 덮어쓰지 않는다.
    @Update("""
            UPDATE article SET source_revision = #{a.sourceRevision}, title = #{a.title}, body = #{a.body},
                   publisher = #{a.publisher}, author = #{a.author}, published_date = #{a.publishedDate},
                   source_url = #{a.sourceUrl}, license_code = #{a.licenseCode}, license_url = #{a.licenseUrl}
             WHERE article_id = #{id} AND source_provider = #{a.sourceProvider}
               AND source_article_key = #{a.sourceArticleKey} AND source_revision = #{previous}
            """)
    int correct(@Param("id") long id, @Param("previous") String previous, @Param("a") Article article);

    @Select("""
            SELECT article_id FROM article
            WHERE source_provider = #{provider} AND source_article_key = #{key}
            """)
    Optional<Long> findIdBySource(@Param("provider") String provider, @Param("key") String key);

    record StoredSource(long articleId, String sourceRevision) { }

    @Select("""
            SELECT article_id, source_revision FROM article
            WHERE source_provider = #{provider} AND source_article_key = #{key}
            """)
    Optional<StoredSource> findSource(@Param("provider") String provider, @Param("key") String key);

    @Select("""
            SELECT source_provider, source_article_key, source_revision, source_lang,
                   title, body, publisher, author, published_date, source_url, license_code, license_url
            FROM article WHERE article_id = #{articleId}
            """)
    Optional<Article> findById(long articleId);
}
