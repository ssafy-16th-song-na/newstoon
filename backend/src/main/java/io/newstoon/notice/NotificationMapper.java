package io.newstoon.notice;

import org.apache.ibatis.annotations.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Mapper
interface NotificationMapper {
    record Source(String id, String title, LocalDateTime publishedAt) { }

    @Select("SELECT COUNT(*) FROM users WHERE user_id = #{userId} AND status = 'ACTIVE' AND notice_opt_in")
    boolean enabled(long userId);

    @Select("SELECT toon_id AS id, title, created_at AS published_at FROM newstoon")
    List<Source> stories();

    @Select("SELECT notice_id AS id, title, updated_at AS published_at FROM notice WHERE status = 'PUBLISHED'")
    List<Source> notices();

    @Select("SELECT item_key FROM reader_notification_read WHERE user_id = #{userId}")
    Set<String> read(long userId);

    @Insert(databaseId = "PostgreSQL", value = """
            INSERT INTO reader_notification_read (user_id, item_key) VALUES (#{userId}, #{key})
            ON CONFLICT (user_id, item_key) DO NOTHING
            """)
    @Insert("""
            MERGE INTO reader_notification_read (user_id, item_key) KEY(user_id, item_key)
            VALUES (#{userId}, #{key})
            """)
    void mark(@Param("userId") long userId, @Param("key") String key);
}
