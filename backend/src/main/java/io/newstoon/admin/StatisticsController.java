package io.newstoon.admin;

import io.newstoon.admin.StatisticsMapper.Filter;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Set;

@RestController
@RequestMapping("/api/admin/statistics")
final class StatisticsController {
    private static final Set<String> OVERVIEW = Set.of("from", "to", "provider", "category", "page", "size");
    private static final Set<String> DETAIL = Set.of("from", "to", "provider", "category");
    private static final Set<String> PROVIDERS = Set.of("POLICY_BRIEFING", "GLOBAL_VOICES", "BANK_OF_KOREA", "NOAA");
    private static final Set<String> CATEGORIES = Set.of("POLICY", "ECONOMY", "IT", "SOCIETY", "GLOBAL");
    private final StatisticsService statistics;

    StatisticsController(StatisticsService statistics) {
        this.statistics = statistics;
    }

    @GetMapping
    StatisticsService.Overview overview(@RequestParam MultiValueMap<String, String> params) {
        var filter = filter(params, null);
        int page = (int) number(one(params, "page", "0"), "page", 0, Integer.MAX_VALUE);
        int size = (int) number(one(params, "size", "20"), "size", 1, 50);
        return statistics.overview(filter, page, size);
    }

    @GetMapping("/toons/{toonId}")
    ResponseEntity<?> detail(@PathVariable String toonId, @RequestParam MultiValueMap<String, String> params) {
        var filter = filter(params, number(toonId, "toonId", 1, Long.MAX_VALUE));
        var article = statistics.detail(filter);
        if (article.isEmpty()) {
            return ResponseEntity.status(404).body(new ErrorBody("TOON_NOT_FOUND", "뉴스툰을 찾을 수 없습니다.", null));
        }
        return ResponseEntity.ok(article.get());
    }

    private static Filter filter(MultiValueMap<String, String> params, Long toonId) {
        if (!(toonId == null ? OVERVIEW : DETAIL).containsAll(params.keySet())) throw new Invalid(null);
        var from = date(params, "from");
        var to = date(params, "to");
        if (from.isAfter(to)) throw new Invalid("to");
        var provider = option(params, "provider", PROVIDERS);
        var category = option(params, "category", CATEGORIES);
        return new Filter(from, to, provider, category, toonId);
    }

    private static String one(MultiValueMap<String, String> params, String field, String fallback) {
        var values = params.get(field);
        if (values == null) return fallback;
        if (values.size() != 1) throw new Invalid(field);
        return values.getFirst();
    }

    private static String option(MultiValueMap<String, String> params, String field, Set<String> allowed) {
        var value = one(params, field, "ALL");
        if (value.equals("ALL")) return null;
        if (!allowed.contains(value)) throw new Invalid(field);
        return value;
    }

    private static LocalDate date(MultiValueMap<String, String> params, String field) {
        String raw = one(params, field, "");
        if (!raw.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") || raw.startsWith("0000")) throw new Invalid(field);
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException invalid) {
            throw new Invalid(field);
        }
    }

    private static long number(String raw, String field, long min, long max) {
        if (!raw.matches("0|[1-9][0-9]{0,18}")) throw new Invalid(field);
        try {
            long value = Long.parseLong(raw);
            if (value < min || value > max) throw new Invalid(field);
            return value;
        } catch (NumberFormatException overflow) {
            throw new Invalid(field);
        }
    }

    private static final class Invalid extends RuntimeException {
        private final String field;

        Invalid(String field) {
            this.field = field;
        }
    }

    record ErrorBody(String code, String message, String field) { }

    @ExceptionHandler(Invalid.class)
    ResponseEntity<ErrorBody> invalid(Invalid error) {
        return ResponseEntity.badRequest().body(new ErrorBody("INVALID_PARAMETER",
                "조회 기간, 필터, 페이지 또는 뉴스툰 ID를 확인해 주세요.", error.field));
    }
}
