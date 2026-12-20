package io.newstoon.feed;

import io.newstoon.feed.ViewEventService.Event;
import io.newstoon.feed.ViewEventService.Type;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.OffsetDateTime;
import java.util.Optional;

@Mapper
interface ViewEventMapper {
    // 비회원 세션도 행 자체는 존재하므로 회원 ID만 조회하지 않는다.
    record Session(String viewSessionId, Long userId) { }

    @Select("SELECT view_session_id, user_id FROM view_session WHERE view_session_id = #{sessionId}")
    Optional<Session> session(@Param("sessionId") String sessionId);

    @Insert("INSERT INTO view_session (view_session_id, user_id) VALUES (#{sessionId}, #{userId,jdbcType=BIGINT})")
    void createSession(@Param("sessionId") String sessionId, @Param("userId") Long userId);

    @Select("""
            SELECT occurred_at FROM view_event
             WHERE view_session_id = #{sessionId} AND toon_id = #{toonId} AND event_type = #{type}
            """)
    Optional<OffsetDateTime> occurredAt(@Param("sessionId") String sessionId, @Param("toonId") long toonId,
                                       @Param("type") Type type);

    @Insert("""
            INSERT INTO view_event (view_session_id, toon_id, event_type, occurred_at)
            VALUES (#{event.viewSessionId}, #{toonId}, #{event.eventType}, #{event.occurredAt})
            """)
    void insert(@Param("toonId") long toonId, @Param("event") Event event);
}
