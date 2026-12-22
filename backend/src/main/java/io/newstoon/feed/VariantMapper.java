package io.newstoon.feed;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.Optional;

@Mapper
interface VariantMapper {
    record Row(String generationId, long toonId, String sourceRevision, String promptVersion,
               String styleKey, String cacheKey, Long ownerId, String generationSource, String cutsJson) { }

    @Select("SELECT article_id FROM newstoon WHERE toon_id = #{toonId}")
    Optional<Long> articleId(long toonId);

    String CURRENT = """
            SELECT v.generation_id, v.toon_id, v.source_revision, v.prompt_version,
                   v.style_key, v.cache_key, v.owner_id, v.generation_source, v.cuts_json
              FROM newstoon_variant v
              JOIN newstoon t ON t.toon_id = v.toon_id
              JOIN article a ON a.article_id = t.article_id
             WHERE v.source_revision IS NOT DISTINCT FROM a.source_revision
               AND v.prompt_version = #{version}
               AND (v.owner_id IS NULL OR v.owner_id = #{viewer})
            """;

    @Select(CURRENT + " AND v.toon_id = #{toonId} AND v.cache_key = #{key}")
    Optional<Row> find(@Param("toonId") long toonId, @Param("key") String key,
                       @Param("version") String version, @Param("viewer") Long viewer);

    @Select(CURRENT + " AND v.generation_id = #{id}")
    Optional<Row> image(@Param("id") String id, @Param("version") String version, @Param("viewer") Long viewer);

    // 같은 키의 손상된 파일을 복구할 때만 기존 행을 바꾼다.
    @Insert(databaseId = "PostgreSQL", value = """
            INSERT INTO newstoon_variant (generation_id, toon_id, source_revision, prompt_version, style_key,
                                         cache_key, owner_id, generation_source, cuts_json)
            VALUES (#{generationId}, #{toonId}, #{sourceRevision}, #{promptVersion},
                    #{styleKey}, #{cacheKey}, #{ownerId}, #{generationSource}, #{cutsJson})
            ON CONFLICT (toon_id, cache_key) DO UPDATE SET
              generation_id = EXCLUDED.generation_id, source_revision = EXCLUDED.source_revision,
              prompt_version = EXCLUDED.prompt_version, style_key = EXCLUDED.style_key,
              owner_id = EXCLUDED.owner_id, generation_source = EXCLUDED.generation_source, cuts_json = EXCLUDED.cuts_json
            """)
    @Insert("""
            MERGE INTO newstoon_variant (generation_id, toon_id, source_revision, prompt_version, style_key,
                                         cache_key, owner_id, generation_source, cuts_json)
            KEY (toon_id, cache_key) VALUES (#{generationId}, #{toonId}, #{sourceRevision}, #{promptVersion},
                                          #{styleKey}, #{cacheKey}, #{ownerId}, #{generationSource}, #{cutsJson})
            """)
    void save(Row row);

    @Select("SELECT user_id FROM users WHERE user_id = #{userId} AND status = 'ACTIVE' FOR UPDATE")
    Optional<Long> lockUser(long userId);

    @Select("SELECT used_count FROM variant_daily WHERE user_id = #{userId} AND usage_day = #{day}")
    Optional<Integer> used(@Param("userId") long userId, @Param("day") LocalDate day);

    @Insert(databaseId = "PostgreSQL", value = """
            INSERT INTO variant_daily (user_id, usage_day, used_count) VALUES (#{userId}, #{day}, #{count})
            ON CONFLICT (user_id, usage_day) DO UPDATE SET used_count = EXCLUDED.used_count
            """)
    @Insert("""
            MERGE INTO variant_daily (user_id, usage_day, used_count)
            KEY (user_id, usage_day) VALUES (#{userId}, #{day}, #{count})
            """)
    void recordUsage(@Param("userId") long userId, @Param("day") LocalDate day, @Param("count") int count);
}
