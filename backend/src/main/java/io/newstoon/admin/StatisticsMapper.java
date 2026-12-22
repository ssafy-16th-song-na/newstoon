package io.newstoon.admin;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Mapper
interface StatisticsMapper {
    record Filter(LocalDate from, LocalDate to, String provider, String category, Long toonId) { }
    record Day(LocalDate startDate, OffsetDateTime aggregatedAt, long starts, long finishes) { }
    record Article(String toonId, String title, String provider, String category) { }
    record Ranked(String toonId, String title, String provider, String category, long starts, long finishes) { }
    record Band(String ageGroup, long members) { }

    String FILTER = """
              AND (CAST(#{filter.provider} AS VARCHAR) IS NULL OR d.source_provider = #{filter.provider})
              AND (CAST(#{filter.category} AS VARCHAR) IS NULL OR d.category = #{filter.category})
              AND (CAST(#{filter.toonId} AS BIGINT) IS NULL OR d.toon_id = #{filter.toonId})
            """;

    // 집계가 완료된 날만 반환한다. 필터에 일치하는 시청이 없는 날도 0건으로 남긴다.
    @Select("""
            SELECT dates.start_date, r.aggregated_at, COALESCE(SUM(d.starts), 0) AS starts,
                   COALESCE(SUM(d.finishes), 0) AS finishes
              FROM (SELECT start_date FROM daily_view_refresh UNION SELECT start_date FROM daily_view_statistics) dates
              LEFT JOIN daily_view_refresh r ON r.start_date = dates.start_date
              LEFT JOIN daily_view_statistics d ON d.start_date = dates.start_date
            """ + FILTER + """
             WHERE dates.start_date BETWEEN #{filter.from} AND #{filter.to}
             GROUP BY dates.start_date, r.aggregated_at ORDER BY dates.start_date
            """)
    List<Day> days(@Param("filter") Filter filter);

    String PERIOD = """
              FROM daily_view_statistics d
             WHERE d.start_date BETWEEN #{filter.from} AND #{filter.to}
            """ + FILTER;

    @Select("SELECT COUNT(DISTINCT d.toon_id) " + PERIOD)
    long count(@Param("filter") Filter filter);

    String ARTICLE = """
            SELECT CAST(n.toon_id AS VARCHAR) AS toon_id, n.title, a.source_provider AS provider, n.category
            """;

    @Select(ARTICLE + """
              FROM newstoon n JOIN article a ON a.article_id = n.article_id
             WHERE n.toon_id = #{id}
            """)
    Optional<Article> article(@Param("id") long id);

    @Select(ARTICLE + """
                 , ranked.starts, ranked.finishes
              FROM (SELECT d.toon_id, SUM(d.starts) AS starts, SUM(d.finishes) AS finishes
            """ + PERIOD + """
                     GROUP BY d.toon_id
                     ORDER BY starts DESC, finishes DESC, d.toon_id
                     LIMIT #{size} OFFSET #{offset}) ranked
              JOIN newstoon n ON n.toon_id = ranked.toon_id
              JOIN article a ON a.article_id = n.article_id
             ORDER BY ranked.starts DESC, ranked.finishes DESC, ranked.toon_id
            """)
    List<Ranked> ranking(@Param("filter") Filter filter, @Param("size") int size, @Param("offset") long offset);

    // 집계한 시작 기록만 사용한다. 회원별 원본 행은 애플리케이션에 넘기지 않는다.
    @Select("""
            SELECT u.age_group, COUNT(DISTINCT u.user_id) AS members
              FROM view_event e
              JOIN view_session s ON s.view_session_id = e.view_session_id
              JOIN users u ON u.user_id = s.user_id
              JOIN daily_view_statistics d ON d.toon_id = e.toon_id AND d.start_date = e.aggregated_date
              JOIN daily_view_refresh r ON r.start_date = d.start_date
             WHERE e.event_type = 'START' AND e.toon_id = #{filter.toonId}
               AND e.aggregated_date BETWEEN #{filter.from} AND #{filter.to}
               AND u.age_group IS NOT NULL
            """ + FILTER + """
             GROUP BY u.age_group
            """)
    List<Band> ages(@Param("filter") Filter filter);
}
