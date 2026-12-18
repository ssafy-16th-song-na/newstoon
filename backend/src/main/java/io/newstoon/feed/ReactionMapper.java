package io.newstoon.feed;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Optional;

@Mapper
interface ReactionMapper {
    record State(String toonId, boolean liked, boolean bookmarked, long likesCount) { }

    @Select("SELECT toon_id FROM newstoon WHERE toon_id = #{toonId} FOR UPDATE")
    Optional<Long> lockToon(@Param("toonId") long toonId);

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
