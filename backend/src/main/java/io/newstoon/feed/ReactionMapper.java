package io.newstoon.feed;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Optional;

@Mapper
interface ReactionMapper {
    record Poll(String toonId, long optionACount, long optionBCount, String choice) { }

    @Select("""
            SELECT CAST(#{toonId} AS VARCHAR) AS toon_id,
                COUNT(CASE WHEN choice = 'A' THEN 1 END) AS option_a_count,
                COUNT(CASE WHEN choice = 'B' THEN 1 END) AS option_b_count,
                MAX(CASE WHEN user_id = #{userId} THEN choice END) AS choice
            FROM toon_vote WHERE toon_id = #{toonId}
            """)
    Poll poll(@Param("userId") long userId, @Param("toonId") long toonId);

    @Insert(databaseId = "PostgreSQL", value = """
            INSERT INTO toon_vote (toon_id, user_id, choice) VALUES (#{toonId}, #{userId}, #{choice})
            ON CONFLICT (toon_id, user_id) DO UPDATE SET choice = EXCLUDED.choice
            """)
    @Insert("MERGE INTO toon_vote (toon_id, user_id, choice) KEY(toon_id, user_id) VALUES (#{toonId}, #{userId}, #{choice})")
    void vote(@Param("userId") long userId, @Param("toonId") long toonId, @Param("choice") String choice);

    record State(String toonId, boolean liked, boolean bookmarked, long likesCount) { }

    @Select("""
            SELECT CAST(n.toon_id AS VARCHAR) AS toon_id,
                   EXISTS (SELECT 1 FROM user_like
                            WHERE user_id = #{userId} AND toon_id = n.toon_id) AS liked,
                   EXISTS (SELECT 1 FROM user_bookmark
                            WHERE user_id = #{userId} AND toon_id = n.toon_id) AS bookmarked,
                   (SELECT COUNT(*) FROM user_like WHERE toon_id = n.toon_id) AS likes_count
              FROM newstoon n
             WHERE n.toon_id = #{toonId}
            """)
    Optional<State> state(@Param("userId") long userId, @Param("toonId") long toonId);

    @Delete("DELETE FROM user_like WHERE user_id = #{userId} AND toon_id = #{toonId}")
    int removeLike(@Param("userId") long userId, @Param("toonId") long toonId);

    @Insert("INSERT INTO user_like (user_id, toon_id) VALUES (#{userId}, #{toonId})")
    void addLike(@Param("userId") long userId, @Param("toonId") long toonId);

    @Delete("DELETE FROM user_bookmark WHERE user_id = #{userId} AND toon_id = #{toonId}")
    int removeBookmark(@Param("userId") long userId, @Param("toonId") long toonId);

    @Insert("INSERT INTO user_bookmark (user_id, toon_id) VALUES (#{userId}, #{toonId})")
    void addBookmark(@Param("userId") long userId, @Param("toonId") long toonId);
}
