package io.newstoon.feed;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Mapper
interface FeedMapper {
    @Select("SELECT toon_id FROM newstoon WHERE toon_id = #{toonId} FOR UPDATE")
    Optional<Long> lockToon(@Param("toonId") long toonId);

    // 정정 도중에도 한 쿼리에서 같은 버전의 출처와 컷을 읽는다. 본문·대본 원본은 가져오지 않는다.
    @Select("""
            <script>
            SELECT n.toon_id, n.category, n.title, n.summary, n.adaptation,
                   a.source_provider, a.title AS original_title, a.publisher, a.author, a.published_date,
                   a.source_lang, a.source_url, a.license_code, a.license_url,
                   c.cut_order, c.image_url, c.alt_text, c.bubble_type, c.speaker_name, c.caption_text, c.note
              FROM newstoon n
              JOIN article a ON a.article_id = n.article_id
              JOIN newstoon_cut c ON c.toon_id = n.toon_id
            <if test="bookmarkedBy != null">
              JOIN user_bookmark b ON b.toon_id = n.toon_id AND b.user_id = #{bookmarkedBy}
            </if>
             WHERE n.generation_source IN ('PREGENERATED', 'GMS')
               AND CHAR_LENGTH(TRIM(n.storyboard_json)) > 0
               AND ((a.source_provider = 'GLOBAL_VOICES' AND n.category = 'GLOBAL')
                 OR (a.source_provider = 'POLICY_BRIEFING' AND n.category != 'GLOBAL')
                 OR (a.source_provider = 'BANK_OF_KOREA' AND n.category = 'ECONOMY' AND n.generation_source = 'PREGENERATED')
                 OR (a.source_provider = 'NOAA' AND n.category = 'GLOBAL' AND n.generation_source = 'PREGENERATED'))
            <if test="toonId != null">
               AND n.toon_id = #{toonId}
            </if>
            <choose>
              <when test="category == 'DOMESTIC'">
               AND a.source_provider IN ('POLICY_BRIEFING', 'BANK_OF_KOREA')
              </when>
              <when test="category != 'ALL'">
               AND n.category = #{category}
              </when>
            </choose>
             ORDER BY
            <if test="bookmarkedBy != null">
                      b.bookmark_id DESC,
            </if>
                      a.published_date DESC, n.toon_id DESC, c.cut_order
            </script>
            """)
    List<Row> find(@Param("category") String category, @Param("toonId") Long toonId,
                   @Param("bookmarkedBy") Long bookmarkedBy);

    record Row(long toonId, String category, String title, String summary, String adaptation,
               String sourceProvider, String originalTitle, String publisher, String author, LocalDate publishedDate,
               String sourceLang, String sourceUrl, String licenseCode, String licenseUrl,
               int cutOrder, String imageUrl, String altText, String bubbleType, String speakerName,
               String captionText, String note) { }
}
