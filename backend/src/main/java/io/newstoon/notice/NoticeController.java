package io.newstoon.notice;

import io.newstoon.notice.Notice.Status;
import io.newstoon.notice.NoticeRequest.Invalid;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import tools.jackson.core.JacksonException;

import java.net.URI;
import java.util.Set;

@RestController
final class NoticeController {
    private static final String PUBLIC = "/api/notices";
    private static final String ADMIN = "/api/admin/notices";
    private static final Set<String> FILTERS = Set.of("category", "q", "page", "size");
    private final NoticeService notices;

    NoticeController(NoticeService notices) {
        this.notices = notices;
    }

    @GetMapping({PUBLIC, PUBLIC + "/"})
    NoticeService.Page published(@RequestParam MultiValueMap<String, String> params) {
        // 관리자 토큰을 보낸 경우에도 홈 목록과 전체 건수는 공개 공지로 한정한다.
        return page(params, Status.PUBLISHED);
    }

    @GetMapping(PUBLIC + "/{noticeId}")
    Notice view(@PathVariable String noticeId, HttpServletRequest request) {
        return notices.published(id(noticeId), "GET".equals(request.getMethod()));
    }

    @GetMapping(ADMIN)
    NoticeService.Page manage(@RequestParam MultiValueMap<String, String> params) {
        String value = one(params, "status", "ALL");
        params.remove("status");
        return page(params, value.equals("ALL") ? null : NoticeRequest.status(value));
    }

    @GetMapping(ADMIN + "/{noticeId}")
    Notice detail(@PathVariable String noticeId) {
        return notices.detail(id(noticeId));
    }

    @PostMapping(value = ADMIN, consumes = "application/json")
    ResponseEntity<Notice> create(@RequestBody byte[] json) {
        var notice = notices.create(NoticeRequest.parse(json, true));
        return ResponseEntity.created(URI.create(ADMIN + "/" + notice.id())).body(notice);
    }

    @PutMapping(value = ADMIN + "/{noticeId}", consumes = "application/json")
    Notice edit(@PathVariable String noticeId, @RequestBody byte[] json) {
        return notices.edit(id(noticeId), NoticeRequest.parse(json, false));
    }

    @PatchMapping(value = ADMIN + "/{noticeId}/status", consumes = "application/json")
    Notice changeStatus(@PathVariable String noticeId, @RequestBody byte[] json) {
        return notices.changeStatus(id(noticeId), NoticeRequest.parseStatus(json));
    }

    @PatchMapping(value = ADMIN + "/{noticeId}/pin", consumes = "application/json")
    Notice changePin(@PathVariable String noticeId, @RequestBody byte[] json) {
        return notices.changePin(id(noticeId), NoticeRequest.parsePin(json));
    }

    @DeleteMapping(ADMIN + "/{noticeId}")
    ResponseEntity<Void> delete(@PathVariable String noticeId) {
        notices.delete(id(noticeId));
        return ResponseEntity.noContent().build();
    }

    private NoticeService.Page page(MultiValueMap<String, String> params, Status status) {
        if (!FILTERS.containsAll(params.keySet())) throw new Invalid(null);
        String category = one(params, "category", "ALL");
        String q = one(params, "q", "").strip();
        if (q.codePointCount(0, q.length()) > 200 || q.codePoints().anyMatch(Character::isISOControl)) {
            throw new Invalid("q");
        }
        int page = (int) number(one(params, "page", "0"), "page", 0, Integer.MAX_VALUE);
        int size = (int) number(one(params, "size", "20"), "size", 1, 50);
        return notices.page(status, category.equals("ALL") ? null : NoticeRequest.category(category), q, page, size);
    }

    private static String one(MultiValueMap<String, String> params, String field, String fallback) {
        var values = params.get(field);
        if (values == null) return fallback;
        if (values.size() != 1) throw new Invalid(field);
        return values.getFirst();
    }

    private static long id(String value) {
        return number(value, "noticeId", 1, Long.MAX_VALUE);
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

    record ErrorBody(String code, String message, String field) { }

    @ExceptionHandler({Invalid.class, JacksonException.class, HttpMessageNotReadableException.class})
    ResponseEntity<ErrorBody> invalid(Exception error) {
        return ResponseEntity.badRequest().body(new ErrorBody("INVALID_PARAMETER",
                "공지 입력값 또는 조회 조건을 확인해 주세요.", error instanceof Invalid e ? e.field : null));
    }

    @ExceptionHandler(NoticeService.NotFound.class)
    ResponseEntity<ErrorBody> notFound() {
        return ResponseEntity.status(404).body(new ErrorBody("NOTICE_NOT_FOUND", "공지를 찾을 수 없습니다.", null));
    }
}
