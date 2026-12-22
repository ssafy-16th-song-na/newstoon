package io.newstoon.feed;

import io.newstoon.feed.ViewEventService.Event;
import io.newstoon.feed.ViewEventService.Type;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

@Mapper
interface ViewEventMapper {
    // 비회원 세션도 행 자체는 존재하므로 회원 ID만 조회하지 않는다.
    record Session(String viewSessionId, Long userId) { }

    @Select("SELECT view_session_id, user_id FROM view_session WHERE view_session_id = #{sessionId}")
    Optional<Session> session(@Param("sessionId") String sessionId);

    @Insert(databaseId = "PostgreSQL", value = """
            INSERT INTO view_session (view_session_id, user_id) VALUES (#{sessionId}, #{userId,jdbcType=BIGINT})
            ON CONFLICT (view_session_id) DO NOTHING
            """)
    @Insert("INSERT INTO view_session (view_session_id, user_id) VALUES (#{sessionId}, #{userId,jdbcType=BIGINT})")
    int createSession(@Param("sessionId") String sessionId, @Param("userId") Long userId);

    record EventTime(OffsetDateTime occurredAt, int subMicroNanos) {
        OffsetDateTime exact() {
            return occurredAt.plusNanos(subMicroNanos);
        }
    }

    String EVENT = " FROM view_event WHERE view_session_id = #{sessionId} AND toon_id = #{toonId} AND event_type = #{type}";

    @Select(databaseId = "PostgreSQL", value = "SELECT occurred_at, sub_micro_nanos" + EVENT)
    @Select("SELECT occurred_at, 0 AS sub_micro_nanos" + EVENT)
    Optional<EventTime> occurredAt(@Param("sessionId") String sessionId, @Param("toonId") long toonId,
                                   @Param("type") Type type);

    default void insert(long toonId, Event event) {
        // PostgreSQL JDBC는 나노초를 반올림한다. 날짜 집계에는 버림값을, 순서 판정에는 원래 시각을 쓴다.
        var time = event.occurredAt();
        insertEvent(toonId, event, time.truncatedTo(ChronoUnit.MICROS), time.getNano() % 1000);
    }

    @Insert(databaseId = "PostgreSQL", value = """
            INSERT INTO view_event (view_session_id, toon_id, event_type, occurred_at, sub_micro_nanos)
            VALUES (#{event.viewSessionId}, #{toonId}, #{event.eventType}, #{micros}, #{nanos})
            """)
    @Insert("""
            INSERT INTO view_event (view_session_id, toon_id, event_type, occurred_at)
            VALUES (#{event.viewSessionId}, #{toonId}, #{event.eventType}, #{event.occurredAt})
            """)
    void insertEvent(@Param("toonId") long toonId, @Param("event") Event event,
                     @Param("micros") OffsetDateTime micros, @Param("nanos") int nanos);
}
