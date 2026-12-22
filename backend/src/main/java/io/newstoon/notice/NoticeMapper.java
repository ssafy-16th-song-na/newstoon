package io.newstoon.notice;

import io.newstoon.notice.Notice.Category;
import io.newstoon.notice.Notice.Status;
import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Optional;

@Mapper
interface NoticeMapper {
    String FIELDS = "notice_id AS id, category, title, content, author, is_pinned, status, views, created_at, updated_at";
    String COLUMNS = "SELECT " + FIELDS + " FROM ";
    String FILTER = """
            WHERE (CAST(#{status} AS VARCHAR) IS NULL OR status = #{status})
              AND (CAST(#{category} AS VARCHAR) IS NULL OR category = #{category})
              AND (#{q} = '' OR POSITION(LOWER(#{q}) IN LOWER(title)) > 0
                             OR POSITION(LOWER(#{q}) IN LOWER(content)) > 0
                             OR POSITION(LOWER(#{q}) IN LOWER(author)) > 0)
            """;

    @Select("SELECT COUNT(*) FROM notice " + FILTER)
    long count(Status status, Category category, String q);

    @Select(COLUMNS + "notice " + FILTER + """
            ORDER BY is_pinned DESC, created_at DESC, notice_id DESC
            LIMIT #{size} OFFSET #{offset}
            """)
    List<Notice> list(Status status, Category category, String q, int size, long offset);

    @Select(COLUMNS + "notice WHERE notice_id = #{id}")
    Optional<Notice> find(long id);

    @Select(COLUMNS + "notice WHERE notice_id = #{id} AND status = 'PUBLISHED'")
    Optional<Notice> findPublished(long id);

    // 공개 여부 확인, 조회수 증가, 응답 조회를 같은 문장으로 처리한다. 숨김·삭제된 행은 반환하지 않는다.
    @Select(databaseId = "PostgreSQL", affectData = true, value = """
            UPDATE notice SET views = views + 1 WHERE notice_id = #{id} AND status = 'PUBLISHED'
            RETURNING
            """ + FIELDS)
    @Select(value = COLUMNS + """
            FINAL TABLE (UPDATE notice SET views = views + 1 WHERE notice_id = #{id} AND status = 'PUBLISHED')
            """, affectData = true)
    @Options(flushCache = Options.FlushCachePolicy.TRUE, useCache = false)
    Optional<Notice> viewPublished(long id);

    @Select(databaseId = "PostgreSQL", affectData = true, value = """
            INSERT INTO notice (category, title, content, author, is_pinned, status)
            VALUES (#{category}, #{title}, #{content}, #{author}, #{isPinned}, #{status})
            RETURNING
            """ + FIELDS)
    @Select(value = COLUMNS + """
            FINAL TABLE (INSERT INTO notice (category, title, content, author, is_pinned, status)
                         VALUES (#{category}, #{title}, #{content}, #{author}, #{isPinned}, #{status}))
            """, affectData = true)
    @Options(flushCache = Options.FlushCachePolicy.TRUE, useCache = false)
    Notice insert(NoticeRequest request);

    // 본문만 편집할 때 별도로 변경한 공개 상태와 고정 여부를 덮어쓰지 않는다.
    @Update("""
            UPDATE notice SET category = COALESCE(#{request.category}, category),
                title = #{request.title}, content = #{request.content},
                author = COALESCE(#{request.author}, author),
                is_pinned = COALESCE(#{request.isPinned}, is_pinned),
                status = COALESCE(#{request.status}, status), updated_at = CURRENT_TIMESTAMP
            WHERE notice_id = #{id}
            """)
    int edit(long id, NoticeRequest request);

    @Update("UPDATE notice SET status = #{status}, updated_at = CURRENT_TIMESTAMP WHERE notice_id = #{id}")
    int changeStatus(long id, Status status);

    @Update("UPDATE notice SET is_pinned = #{pinned}, updated_at = CURRENT_TIMESTAMP WHERE notice_id = #{id}")
    int changePin(long id, boolean pinned);

    @Delete("DELETE FROM notice WHERE notice_id = #{id}")
    int delete(long id);
}
