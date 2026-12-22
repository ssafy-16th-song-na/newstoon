package io.newstoon.batch;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.time.OffsetDateTime;

@Mapper
interface DailyViewStatisticsMapper {
    record Totals(long starts, long finishes) { }

    @Update("""
            UPDATE view_event SET aggregated_date = #{date}
             WHERE event_type = 'START' AND aggregated_date IS NULL
               AND occurred_at >= #{from} AND occurred_at < #{until}
            """)
    void includeStarts(@Param("date") LocalDate date, @Param("from") OffsetDateTime from,
                       @Param("until") OffsetDateTime until);

    @Update(databaseId = "PostgreSQL", value = """
            INSERT INTO daily_view_refresh (start_date, aggregated_at) VALUES (#{date}, CURRENT_TIMESTAMP)
            ON CONFLICT (start_date) DO UPDATE SET aggregated_at = EXCLUDED.aggregated_at
            """)
    @Update("""
            MERGE INTO daily_view_refresh (start_date, aggregated_at) KEY (start_date)
            VALUES (#{date}, CURRENT_TIMESTAMP(9))
            """)
    void markRefreshed(@Param("date") LocalDate date);

    @Delete("DELETE FROM daily_view_statistics WHERE start_date = #{date}")
    void clear(@Param("date") LocalDate date);

    // 세션·기사·유형은 고유하다. 날짜는 시작에만 적용해 다음 날 도달한 경우도 포함한다.
    @Insert("""
            INSERT INTO daily_view_statistics (start_date, source_provider, category, toon_id, starts, finishes)
            SELECT #{date}, a.source_provider, n.category, s.toon_id, COUNT(*), COUNT(f.view_session_id)
              FROM view_event s
              JOIN newstoon n ON n.toon_id = s.toon_id
              JOIN article a ON a.article_id = n.article_id
              LEFT JOIN view_event f ON f.view_session_id = s.view_session_id
                   AND f.toon_id = s.toon_id AND f.event_type = 'FINISH' AND f.occurred_at >= s.occurred_at
             WHERE s.event_type = 'START' AND s.aggregated_date = #{date}
             GROUP BY a.source_provider, n.category, s.toon_id
            """)
    int aggregate(@Param("date") LocalDate date);

    @Select("""
            SELECT COALESCE(SUM(starts), 0) AS starts, COALESCE(SUM(finishes), 0) AS finishes
              FROM daily_view_statistics WHERE start_date = #{date}
            """)
    Totals totals(@Param("date") LocalDate date);
}
