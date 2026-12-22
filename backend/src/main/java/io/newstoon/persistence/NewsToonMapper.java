package io.newstoon.persistence;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Optional;

@Mapper
interface NewsToonMapper {
    @Select("""
            SELECT EXISTS (
                SELECT 1 FROM newstoon_cut
                 WHERE image_url = CONCAT(#{folder}, '0', cut_order, '.jpg')
                 GROUP BY toon_id HAVING COUNT(*) = 4
            )
            """)
    boolean hasPublishedImages(String folder);

    @Insert("""
            INSERT INTO newstoon (article_id, title, summary, category, adaptation, generation_source, storyboard_json, batch_execution_id)
            SELECT article_id, #{title}, #{summary}, #{category}, #{adaptation}, #{generationSource}, #{storyboardJson},
                   #{batchExecutionId}
            FROM article
            WHERE article_id = #{articleId}
              AND ((source_provider = 'GLOBAL_VOICES' AND #{category} = 'GLOBAL')
                OR (source_provider = 'POLICY_BRIEFING' AND #{category} <> 'GLOBAL')
                OR (source_provider = 'BANK_OF_KOREA' AND #{category} = 'ECONOMY' AND #{generationSource} = 'PREGENERATED')
                OR (source_provider = 'NOAA' AND #{category} = 'GLOBAL' AND #{generationSource} = 'PREGENERATED'))
            """)
    int insert(NewsToon toon);

    @Update("""
            UPDATE newstoon SET title = #{title}, summary = #{summary}, category = #{category},
                   adaptation = #{adaptation}, generation_source = #{generationSource}, storyboard_json = #{storyboardJson},
                   batch_execution_id = #{batchExecutionId}
             WHERE article_id = #{articleId}
            """)
    int correct(NewsToon toon);

    @Delete("DELETE FROM newstoon_cut WHERE toon_id = #{toonId}")
    int deleteCuts(long toonId);

    @Select("SELECT toon_id FROM newstoon WHERE article_id = #{articleId}")
    Optional<Long> findIdByArticle(long articleId);

    @Insert("""
            INSERT INTO newstoon_cut (toon_id, cut_order, image_url, alt_text, bubble_type,
                                      speaker_name, caption_text, note)
            VALUES (#{toonId}, #{cut.cutOrder}, #{cut.imageUrl}, #{cut.altText}, #{cut.bubbleType},
                    #{cut.speakerName}, #{cut.captionText}, #{cut.note})
            """)
    int insertCut(@Param("toonId") long toonId, @Param("cut") NewsToonCut cut);

    @Select("""
            SELECT article_id, title, summary, category, adaptation, generation_source, storyboard_json, batch_execution_id
            FROM newstoon WHERE toon_id = #{toonId}
            """)
    Optional<NewsToon> findById(long toonId);

    @Select("""
            SELECT cut_order, image_url, alt_text, bubble_type, speaker_name, caption_text, note
            FROM newstoon_cut WHERE toon_id = #{toonId} ORDER BY cut_order
            """)
    List<NewsToonCut> findCuts(long toonId);
}
