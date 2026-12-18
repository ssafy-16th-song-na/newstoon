package io.newstoon.feed;

import io.newstoon.feed.ReactionService.Kind;
import io.newstoon.persistence.UserMapper.Profile;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;
import java.util.Set;
import java.util.function.LongFunction;

@RestController
final class FeedController {
    static final ErrorBody INVALID_ID = new ErrorBody("INVALID_PARAMETER", "toonId는 양의 64비트 정수여야 합니다.", "toonId");
    private static final Logger log = LoggerFactory.getLogger(FeedController.class);
    private static final Set<String> CATEGORIES = Set.of("ALL", "DOMESTIC", "POLICY", "ECONOMY", "IT", "SOCIETY", "GLOBAL");
    private final FeedService feed;
    private final ReactionService reactions;

    FeedController(FeedService feed, ReactionService reactions) {
        this.feed = feed;
        this.reactions = reactions;
    }

    record ErrorBody(String code, String message, String field) { }

    @GetMapping({"/api/toons", "/api/toons/"})
    ResponseEntity<?> page(@RequestParam MultiValueMap<String, String> query) {
        return page(query, null);
    }

    @GetMapping("/api/users/me/bookmarks")
    ResponseEntity<?> bookmarks(@AuthenticationPrincipal Profile user,
                                @RequestParam MultiValueMap<String, String> query) {
        return page(query, Long.parseLong(user.userId()));
    }

    private ResponseEntity<?> page(MultiValueMap<String, String> query, Long bookmarkedBy) {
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
        return ResponseEntity.ok(feed.page(category, (int) page, (int) size, bookmarkedBy));
    }

    @GetMapping("/api/toons/{toonId}")
    ResponseEntity<?> detail(@PathVariable String toonId, HttpServletRequest request) {
        return withToon(toonId, request, feed::detail);
    }

    @GetMapping("/api/toons/{toonId}/reactions")
    ResponseEntity<?> state(@PathVariable String toonId, HttpServletRequest request,
                            @AuthenticationPrincipal Profile user) {
        return withToon(toonId, request, id -> reactions.state(Long.parseLong(user.userId()), id));
    }

    @PostMapping("/api/toons/{toonId}/like")
    ResponseEntity<?> like(@PathVariable String toonId, HttpServletRequest request,
                           @AuthenticationPrincipal Profile user) {
        return withToon(toonId, request, id -> reactions.toggle(Long.parseLong(user.userId()), id, Kind.LIKE));
    }

    @PostMapping("/api/toons/{toonId}/bookmark")
    ResponseEntity<?> bookmark(@PathVariable String toonId, HttpServletRequest request,
                               @AuthenticationPrincipal Profile user) {
        return withToon(toonId, request, id -> reactions.toggle(Long.parseLong(user.userId()), id, Kind.BOOKMARK));
    }

    private static ResponseEntity<?> withToon(String toonId, HttpServletRequest request,
                                              LongFunction<? extends Optional<?>> operation) {
        long id = number(toonId);
        // Spring이 경로 변수에서 분리하는 세미콜론 뒤도 원래 ID 입력에 포함된다.
        if (id < 1 || request.getRequestURI().contains(";")) {
            return ResponseEntity.badRequest().body(INVALID_ID);
        }
        var result = operation.apply(id);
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
        log.error("뉴스툰 요청 실패 type={}", error.getClass().getSimpleName());
        return ResponseEntity.internalServerError().body(
                new ErrorBody("INTERNAL_ERROR", "뉴스툰 요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.", null));
    }
}
