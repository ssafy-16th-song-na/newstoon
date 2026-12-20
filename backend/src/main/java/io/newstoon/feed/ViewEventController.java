package io.newstoon.feed;

import io.newstoon.feed.FeedController.ErrorBody;
import io.newstoon.feed.ViewEventService.Event;
import io.newstoon.feed.ViewEventService.Type;
import io.newstoon.persistence.UserMapper.Profile;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.Locale;
import java.util.regex.Pattern;

@RestController
final class ViewEventController {
    private static final Pattern SESSION = Pattern.compile(
            "(?i)[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private final ViewEventService service;

    ViewEventController(ViewEventService service) {
        this.service = service;
    }

    @PostMapping(value = "/api/toons/{toonId}/view-events", consumes = "application/json")
    ResponseEntity<?> record(@PathVariable String toonId, HttpServletRequest request,
                             @AuthenticationPrincipal Profile user, @RequestBody byte[] body) {
        // 인증 헤더가 있는데 Bearer 인증이 성립하지 않은 요청은 비회원으로 기록하지 않는다.
        var headers = Collections.list(request.getHeaders(HttpHeaders.AUTHORIZATION));
        if (headers.size() > 1 || (user == null && !headers.isEmpty())) {
            return ResponseEntity.status(401).header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                    .body(new ErrorBody("INVALID_TOKEN", "인증 정보를 확인해 주세요.", null));
        }
        if (!toonId.matches("[1-9][0-9]{0,18}") || request.getRequestURI().contains(";")) {
            return ResponseEntity.badRequest().body(FeedController.INVALID_ID);
        }
        long id;
        try {
            id = Long.parseLong(toonId);
        } catch (NumberFormatException e) {
            return ResponseEntity.badRequest().body(FeedController.INVALID_ID);
        }
        if (request.getQueryString() != null || body.length > 4096) return invalid("body");
        var input = JSON.readTree(body);
        if (!input.isObject() || input.size() != 3) return invalid("body");
        var session = input.path("viewSessionId");
        if (!session.isString() || !SESSION.matcher(session.asString()).matches()) return invalid("viewSessionId");
        if (!input.path("eventType").isString()) return invalid("eventType");
        Type type;
        try {
            type = Type.valueOf(input.get("eventType").asString());
        } catch (IllegalArgumentException e) {
            return invalid("eventType");
        }
        if (!input.path("occurredAt").isString()) return invalid("occurredAt");
        OffsetDateTime time;
        try {
            time = OffsetDateTime.parse(input.get("occurredAt").asString());
        } catch (DateTimeParseException e) {
            return invalid("occurredAt");
        }
        var event = new Event(session.asString().toLowerCase(Locale.ROOT), type, time);
        Long userId = user == null ? null : Long.valueOf(user.userId());
        return switch (service.record(id, userId, event)) {
            case ACCEPTED -> ResponseEntity.noContent().build();
            case NOT_FOUND -> ResponseEntity.status(404).body(
                    new ErrorBody("TOON_NOT_FOUND", "공개된 뉴스툰을 찾을 수 없습니다.", null));
            case SESSION_CONFLICT -> ResponseEntity.status(409).body(
                    new ErrorBody("VIEW_SESSION_CONFLICT", "새 보기 세션을 시작해 주세요.", "viewSessionId"));
            case INVALID_ORDER -> ResponseEntity.status(409).body(
                    new ErrorBody("INVALID_EVENT_ORDER", "해당 기사의 시청 시작과 도달 순서를 확인해 주세요.", "occurredAt"));
        };
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, JacksonException.class})
    ResponseEntity<ErrorBody> malformed() {
        return invalid("body");
    }

    private ResponseEntity<ErrorBody> invalid(String field) {
        return ResponseEntity.badRequest().body(
                new ErrorBody("INVALID_PARAMETER", "시청 이벤트 입력값을 확인해 주세요.", field));
    }
}
