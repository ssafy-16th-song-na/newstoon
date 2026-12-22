package io.newstoon.feed;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
interface CommentMapper {
    record Comment(String id, String toonId, String author, String content, LocalDateTime createdAt,
                   @JsonProperty("isMine") boolean isMine) { }

    String COLUMNS = """
            SELECT CAST(c.comment_id AS VARCHAR) AS id, CAST(c.toon_id AS VARCHAR) AS toon_id,
                   u.nickname AS author, c.content, c.created_at,
                   CASE WHEN c.user_id = #{viewerId,jdbcType=BIGINT} THEN TRUE ELSE FALSE END AS is_mine
              FROM
            """;

    @Select("SELECT COUNT(*) FROM toon_comment WHERE toon_id = #{toonId}")
    long count(long toonId);

    @Select(COLUMNS + """
            toon_comment c JOIN users u ON u.user_id = c.user_id
             WHERE c.toon_id = #{toonId}
             ORDER BY c.comment_id DESC
             LIMIT #{size} OFFSET #{offset}
            """)
    List<Comment> list(long toonId, Long viewerId, int size, long offset);

    @Select(databaseId = "PostgreSQL", affectData = true, value = """
            WITH added AS (
                INSERT INTO toon_comment (toon_id, user_id, content) VALUES (#{toonId}, #{viewerId}, #{content})
                RETURNING *
            )
            """ + COLUMNS + "added c JOIN users u ON u.user_id = c.user_id")
    @Select(value = COLUMNS + """
            FINAL TABLE (INSERT INTO toon_comment (toon_id, user_id, content)
                         VALUES (#{toonId}, #{viewerId}, #{content})) c
            JOIN users u ON u.user_id = c.user_id
            """, affectData = true)
    @Options(flushCache = Options.FlushCachePolicy.TRUE, useCache = false)
    Comment insert(long toonId, long viewerId, String content);

    @Delete("DELETE FROM toon_comment WHERE comment_id = #{commentId} AND user_id = #{userId}")
    int deleteOwn(long commentId, long userId);

    @Select("SELECT EXISTS (SELECT 1 FROM toon_comment WHERE comment_id = #{commentId})")
    boolean exists(long commentId);
}
