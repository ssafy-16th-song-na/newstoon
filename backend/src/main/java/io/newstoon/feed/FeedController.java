package io.newstoon.feed;

import io.newstoon.feed.ReactionService.Kind;
import io.newstoon.persistence.UserMapper.Profile;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.LongFunction;

@RestController
final class FeedController {
    static final ErrorBody INVALID_ID = new ErrorBody("INVALID_PARAMETER", "toonId는 양의 64비트 정수여야 합니다.", "toonId");
    private static final Logger log = LoggerFactory.getLogger(FeedController.class);
    private static final Set<String> CATEGORIES = Set.of("ALL", "DOMESTIC", "POLICY", "ECONOMY", "IT", "SOCIETY", "GLOBAL");
    private final FeedService feed;
    private final ReactionService reactions;
    private final CommentService comments;

    FeedController(FeedService feed, ReactionService reactions, CommentService comments) {
        this.feed = feed;
        this.reactions = reactions;
        this.comments = comments;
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
        return withPage(query, (page, size) -> ResponseEntity.ok(feed.page(category, page, size, bookmarkedBy)));
    }

    private static ResponseEntity<?> withPage(MultiValueMap<String, String> query,
                                               BiFunction<Integer, Integer, ResponseEntity<?>> operation) {
        long page = number(single(query, "page", "0"));
        if (page < 0 || page > Integer.MAX_VALUE) {
            return invalid("page", "page는 0부터 2147483647까지의 정수여야 합니다.");
        }
        long size = number(single(query, "size", "20"));
        if (size < 1 || size > 50) {
            return invalid("size", "size는 1부터 50까지의 정수여야 합니다.");
        }
        return operation.apply((int) page, (int) size);
    }

    @GetMapping("/api/toons/{toonId}")
    ResponseEntity<?> detail(@PathVariable String toonId, HttpServletRequest request) {
        return withToon(toonId, request, feed::detail);
    }

    @GetMapping("/api/toons/{toonId}/poll")
    ResponseEntity<?> poll(@PathVariable String toonId, HttpServletRequest request,
                           @AuthenticationPrincipal Profile user) {
        long viewer = user == null ? 0L : Long.parseLong(user.userId());
        return withToon(toonId, request, id -> reactions.poll(viewer, id));
    }

    @PostMapping("/api/toons/{toonId}/poll")
    ResponseEntity<?> vote(@PathVariable String toonId, HttpServletRequest request,
                           @AuthenticationPrincipal Profile user, @RequestBody tools.jackson.databind.JsonNode body) {
        var choice = body.path("choice");
        if (body.size() != 1 || !choice.isString() || !Set.of("A", "B").contains(choice.asString())) {
            return invalid("choice", "투표 항목을 선택해 주세요.");
        }
        return withToon(toonId, request, id ->
                reactions.vote(Long.parseLong(user.userId()), id, choice.asString()));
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

    @GetMapping("/api/toons/{toonId}/comments")
    ResponseEntity<?> comments(@PathVariable String toonId, HttpServletRequest request,
                               @AuthenticationPrincipal Profile user,
                               @RequestParam MultiValueMap<String, String> query) {
        Long viewerId = user == null ? null : Long.valueOf(user.userId());
        return withPage(query, (page, size) ->
                withToon(toonId, request, id -> comments.page(id, viewerId, page, size)));
    }

    @PostMapping(value = "/api/toons/{toonId}/comments", consumes = "application/json")
    ResponseEntity<?> addComment(@PathVariable String toonId, HttpServletRequest request,
                                 @AuthenticationPrincipal Profile user, @RequestBody byte[] body) {
        var content = CommentContent.parse(body);
        if (content.isEmpty()) return invalidComment();
        return withToon(toonId, request, 201, id -> comments.add(id, Long.parseLong(user.userId()), content.get()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorBody> invalidComment() {
        return invalid("content", "댓글은 1~300자로 한 줄에 입력해 주세요. 공백만 입력할 수 없습니다.");
    }

    @DeleteMapping("/api/comments/{commentId}")
    ResponseEntity<?> deleteComment(@PathVariable String commentId, HttpServletRequest request,
                                    @AuthenticationPrincipal Profile user) {
        long id = number(commentId);
        if (id < 1 || request.getRequestURI().contains(";")) {
            return invalid("commentId", "commentId는 양의 64비트 정수여야 합니다.");
        }
        return switch (comments.delete(id, Long.parseLong(user.userId()))) {
            case DELETED -> ResponseEntity.noContent().build();
            case FORBIDDEN -> ResponseEntity.status(403).body(
                    new ErrorBody("ACCESS_DENIED", "본인이 작성한 댓글만 삭제할 수 있습니다.", null));
            case NOT_FOUND -> ResponseEntity.status(404).body(
                    new ErrorBody("COMMENT_NOT_FOUND", "댓글을 찾을 수 없습니다.", null));
        };
    }

    private static ResponseEntity<?> withToon(String toonId, HttpServletRequest request,
                                              LongFunction<? extends Optional<?>> operation) {
        return withToon(toonId, request, 200, operation);
    }

    private static ResponseEntity<?> withToon(String toonId, HttpServletRequest request, int status,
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
        return ResponseEntity.status(status).body(result.get());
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
