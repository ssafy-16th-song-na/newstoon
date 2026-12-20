package io.newstoon.admin;

import io.newstoon.admin.StatisticsMapper.Article;
import io.newstoon.admin.StatisticsMapper.Band;
import io.newstoon.admin.StatisticsMapper.Filter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class StatisticsService {
    private static final List<String> BANDS = List.of("10s", "20s", "30s", "40s", "50p");
    private static final int MIN_MEMBERS = 5;
    private final StatisticsMapper mapper;

    StatisticsService(StatisticsMapper mapper) {
        this.mapper = mapper;
    }

    record Metrics(long starts, long finishes, BigDecimal ratePercent) {
        static Metrics of(long starts, long finishes) {
            return new Metrics(starts, finishes, starts == 0 ? null : percent(finishes, starts));
        }
    }

    record Day(LocalDate date, OffsetDateTime aggregatedAt, Metrics metrics) { }
    record Trend(LocalDate from, LocalDate to, OffsetDateTime lastAggregatedAt, Metrics totals, List<Day> days) { }
    record Ranked(Article article, Metrics metrics) { }
    record Overview(Trend trend, List<Ranked> items, int page, int size, long totalElements, boolean hasNext) { }
    record Detail(Article article, Trend trend, List<String> ageGroups, Display display,
                  List<LocalDate> reaggregationDates) { }

    // 가림 처리가 끝난 값만 컨트롤러로 보낸다. 일부만 공개할 때는 합계와 모든 비율도 숨긴다.
    record Display(String status, List<Long> counts, Long respondents, List<BigDecimal> shares) {
        static Display of(long starts, List<Band> rows) {
            if (starts == 0) return new Display("EMPTY", null, null, null);
            if (rows.isEmpty()) return new Display("NO_RESPONSES", null, null, null);
            Map<String, Long> byAge = rows.stream().collect(Collectors.toMap(Band::ageGroup, Band::members));
            var counts = BANDS.stream().map(age -> byAge.getOrDefault(age, 0L))
                    .map(n -> n < MIN_MEMBERS ? null : n).toList();
            if (counts.stream().allMatch(Objects::isNull)) return new Display("SUPPRESSED", null, null, null);
            if (counts.contains(null)) return new Display("PARTIAL", counts, null, null);
            long total = counts.stream().mapToLong(Long::longValue).sum();
            return new Display("VISIBLE", counts, total, counts.stream().map(n -> percent(n, total)).toList());
        }
    }

    public Overview overview(Filter filter, int page, int size) {
        var trend = trend(filter);
        long offset = (long) page * size;
        long count = mapper.count(filter);
        List<Ranked> items = offset >= count ? List.of() : mapper.ranking(filter, size, offset).stream()
                .map(row -> new Ranked(new Article(row.toonId(), row.title(), row.provider(), row.category()),
                        Metrics.of(row.starts(), row.finishes()))).toList();
        return new Overview(trend, items, page, size, count, offset + items.size() < count);
    }

    public Optional<Detail> detail(Filter filter) {
        return mapper.article(filter.toonId()).map(article -> {
            var trend = trend(filter);
            long starts = trend.totals().starts();
            // #42에서 집계한 건수는 보존한다. 당시 포함된 세션을 알 수 없으면 연령대를 추정하지 않는다.
            var legacy = trend.days().stream().filter(d -> d.aggregatedAt() == null && d.metrics().starts() > 0)
                    .map(Day::date).toList();
            var display = legacy.isEmpty() ? Display.of(starts, starts == 0 ? List.of() : mapper.ages(filter)) : null;
            return new Detail(article, trend, BANDS, display, legacy);
        });
    }

    private Trend trend(Filter filter) {
        var days = mapper.days(filter).stream().map(d -> new Day(d.startDate(), d.aggregatedAt(),
                Metrics.of(d.starts(), d.finishes()))).toList();
        long starts = days.stream().mapToLong(d -> d.metrics().starts()).sum();
        long finishes = days.stream().mapToLong(d -> d.metrics().finishes()).sum();
        var last = days.stream().map(Day::aggregatedAt).filter(Objects::nonNull)
                .max(OffsetDateTime::compareTo).orElse(null);
        return new Trend(filter.from(), filter.to(), last, Metrics.of(starts, finishes), days);
    }

    private static BigDecimal percent(long part, long total) {
        return BigDecimal.valueOf(part).movePointRight(2).divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
    }
}
