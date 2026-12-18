package io.newstoon.admin;

import io.newstoon.admin.MemberMapper.Member;
import io.newstoon.persistence.UserMapper.Status;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.util.Set;

@RestController
@RequestMapping("/api/admin/members")
final class MemberController {
    private static final Set<String> FILTERS = Set.of("q", "role", "status", "page", "size");
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private final MemberService members;

    MemberController(MemberService members) {
        this.members = members;
    }

    @GetMapping
    MemberService.Page list(@RequestParam MultiValueMap<String, String> params) {
        if (!FILTERS.containsAll(params.keySet())) throw new Invalid(null);
        String q = one(params, "q", "").strip();
        if (q.codePointCount(0, q.length()) > 254 || q.codePoints().anyMatch(Character::isISOControl)) {
            throw new Invalid("q");
        }
        String role = one(params, "role", "ALL");
        if (!Set.of("ALL", "USER", "ADMIN").contains(role)) throw new Invalid("role");
        String statusFilter = one(params, "status", "ALL");
        int page = (int) number(one(params, "page", "0"), "page", 0, Integer.MAX_VALUE);
        int size = (int) number(one(params, "size", "20"), "size", 1, 50);
        return members.search(q, role.equals("ALL") ? null : role,
                statusFilter.equals("ALL") ? null : status(statusFilter), page, size);
    }

    @GetMapping("/{userId}")
    Member detail(@PathVariable String userId) {
        return members.detail(number(userId, "userId", 1, Long.MAX_VALUE));
    }

    @PatchMapping(value = "/{userId}/status", consumes = "application/json")
    Member changeStatus(@PathVariable String userId, @RequestBody byte[] json) {
        long id = number(userId, "userId", 1, Long.MAX_VALUE);
        var body = JSON.readTree(json);
        if (!body.isObject() || body.size() != 1 || !body.path("status").isString()) throw new Invalid("status");
        return members.changeStatus(id, status(body.get("status").asString()));
    }

    private static Status status(String value) {
        return switch (value) {
            case "ACTIVE" -> Status.ACTIVE;
            case "SUSPENDED" -> Status.SUSPENDED;
            default -> throw new Invalid("status");
        };
    }

    private static String one(MultiValueMap<String, String> params, String field, String fallback) {
        var values = params.get(field);
        if (values == null) return fallback;
        if (values.size() != 1) throw new Invalid(field);
        return values.getFirst();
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

    @ExceptionHandler({Invalid.class, JacksonException.class, HttpMessageNotReadableException.class})
    ResponseEntity<ErrorBody> invalid(Exception error) {
        return ResponseEntity.badRequest().body(new ErrorBody("INVALID_PARAMETER",
                "검색 조건, 회원 ID 또는 이용 상태를 확인해 주세요.", error instanceof Invalid e ? e.field : null));
    }

    @ExceptionHandler(MemberService.NotFound.class)
    ResponseEntity<ErrorBody> notFound() {
        return ResponseEntity.status(404).body(new ErrorBody("MEMBER_NOT_FOUND", "회원을 찾을 수 없습니다.", "userId"));
    }

    @ExceptionHandler(MemberService.AdminProtected.class)
    ResponseEntity<ErrorBody> protectedAdmin() {
        return ResponseEntity.status(409).body(new ErrorBody("ADMIN_PROTECTED",
                "관리자 계정의 이용 상태는 변경할 수 없습니다.", "userId"));
    }
}
