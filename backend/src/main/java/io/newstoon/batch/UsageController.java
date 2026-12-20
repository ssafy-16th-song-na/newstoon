package io.newstoon.batch;

import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/admin/ai/usage")
final class UsageController {
    private static final Set<String> FIELDS = Set.of("from", "to", "executionId", "articleId",
            "purpose", "provider", "model", "groupBy", "page", "size");
    private final UsageReport report;

    UsageController(UsageReport report) {
        this.report = report;
    }

    enum Group { DAY, ARTICLE, MODEL, PURPOSE, EXECUTION }

    record Filter(LocalDate from, LocalDate to, Long executionId, Long articleId, String purpose,
                  String provider, String model, Group groupBy, int page, int size) {
        static Filter parse(MultiValueMap<String, String> params) {
            if (!FIELDS.containsAll(params.keySet())
                    || params.values().stream().anyMatch(v -> v.size() != 1 || v.getFirst().isBlank())) {
                throw new IllegalArgumentException();
            }
            var p = params.toSingleValueMap();
            var from = date(p.getOrDefault("from", ""));
            var to = date(p.getOrDefault("to", ""));
            if (from.isAfter(to) || !to.isBefore(from.plusDays(31))) throw new IllegalArgumentException();
            return new Filter(from, to, id(p.get("executionId")), id(p.get("articleId")),
                    option(p.get("purpose"), "STORYBOARD|IMAGE|CHAT|EMBEDDING"),
                    option(p.get("provider"), "GMS|GLOBAL_VOICES|POLICY_BRIEFING"),
                    option(p.get("model"), "[a-zA-Z0-9._:/-]{1,128}"),
                    Group.valueOf(p.getOrDefault("groupBy", "DAY")),
                    number(p.getOrDefault("page", "0"), 0, Integer.MAX_VALUE),
                    number(p.getOrDefault("size", "20"), 1, 50));
        }

        private static LocalDate date(String value) {
            if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") || value.startsWith("0000")) {
                throw new IllegalArgumentException();
            }
            return LocalDate.parse(value);
        }

        private static String option(String value, String pattern) {
            if (value == null || "ALL".equals(value)) return null;
            if (!value.matches(pattern)) throw new IllegalArgumentException();
            return value;
        }

        private static Long id(String value) {
            if (value == null) return null;
            if (!value.matches("[1-9][0-9]{0,18}")) throw new IllegalArgumentException();
            return Long.valueOf(value);
        }

        private static int number(String value, int min, int max) {
            if (!value.matches("0|[1-9][0-9]{0,9}")) throw new IllegalArgumentException();
            int n = Integer.parseInt(value);
            if (n < min || n > max) throw new IllegalArgumentException();
            return n;
        }
    }

    @GetMapping
    ResponseEntity<?> read(@RequestParam MultiValueMap<String, String> params) {
        Filter filter;
        try {
            filter = Filter.parse(params);
        } catch (IllegalArgumentException | DateTimeException invalid) {
            return ResponseEntity.badRequest().body(Map.of("code", "INVALID_PARAMETER",
                    "message", "조회 기간(최대 31일), 필터, 그룹 또는 페이지를 확인해 주세요."));
        }
        return ResponseEntity.ok(report.read(filter));
    }
}
