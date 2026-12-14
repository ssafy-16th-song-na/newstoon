package io.newstoon.persistence;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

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
