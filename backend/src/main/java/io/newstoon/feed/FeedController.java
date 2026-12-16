package io.newstoon.feed;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequestMapping("/api/toons")
final class FeedController {
    static final ErrorBody INVALID_ID = new ErrorBody("INVALID_PARAMETER", "toonId는 양의 64비트 정수여야 합니다.", "toonId");
    private static final Logger log = LoggerFactory.getLogger(FeedController.class);
    private static final Set<String> CATEGORIES = Set.of("ALL", "DOMESTIC", "POLICY", "ECONOMY", "IT", "SOCIETY", "GLOBAL");
    private final FeedService feed;

    FeedController(FeedService feed) {
        this.feed = feed;
    }

    record ErrorBody(String code, String message, String field) { }

    @GetMapping({"", "/"})
    ResponseEntity<?> page(@RequestParam MultiValueMap<String, String> query) {
        String category = single(query, "category", "ALL");
        if (!CATEGORIES.contains(category)) {
            return invalid("category", "지원하지 않는 카테고리입니다.");
        }
        long page = number(single(query, "page", "0"));
        if (page < 0 || page > Integer.MAX_VALUE) {
            return invalid("page", "page는 0부터 2147483647까지의 정수여야 합니다.");
        }
        long size = number(single(query, "size", "20"));
        if (size < 1 || size > 50) {
            return invalid("size", "size는 1부터 50까지의 정수여야 합니다.");
        }
        return ResponseEntity.ok(feed.page(category, (int) page, (int) size));
    }

    @GetMapping("/{toonId}")
    ResponseEntity<?> detail(@PathVariable String toonId, HttpServletRequest request) {
        long id = number(toonId);
        // Spring이 경로 변수에서 분리하는 세미콜론 뒤도 원래 ID 입력에 포함된다.
        if (id < 1 || request.getRequestURI().contains(";")) {
            return ResponseEntity.badRequest().body(INVALID_ID);
        }
        var result = feed.detail(id);
        if (result.isEmpty()) {
            return ResponseEntity.status(404).body(new ErrorBody("TOON_NOT_FOUND", "공개된 뉴스툰을 찾을 수 없습니다.", null));
        }
        return ResponseEntity.ok(result.get());
    }

    private static ResponseEntity<ErrorBody> invalid(String field, String message) {
        return ResponseEntity.badRequest().body(new ErrorBody("INVALID_PARAMETER", message, field));
    }

    private static String single(MultiValueMap<String, String> query, String key, String fallback) {
        var values = query.get(key);
        if (values == null) {
            return fallback;
        }
        return values.size() == 1 ? values.getFirst() : "";
    }

    private static long number(String value) {
        if (!value.matches("0|[1-9][0-9]{0,18}")) {
            return -1;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException overflow) {
            return -1;
        }
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorBody> failed(Exception error) {
        log.error("피드 조회 실패 type={}", error.getClass().getSimpleName());
        return ResponseEntity.internalServerError().body(
                new ErrorBody("INTERNAL_ERROR", "뉴스툰을 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.", null));
    }
}
