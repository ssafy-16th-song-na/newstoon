package io.newstoon.auth;

import io.newstoon.persistence.UserMapper.Profile;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@RestController
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
final class AuthController {
    private static final Set<String> AGE_GROUPS = Set.of("10s", "20s", "30s", "40s", "50p");
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private static final Pattern EMAIL = Pattern.compile(
            "[a-z0-9_+%'-]+(?:\\.[a-z0-9_+%'-]+)*@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?"
                    + "(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+");
    private final AuthService auth;

    AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/api/auth/signup")
    ResponseEntity<?> signup(@RequestBody JsonNode body) {
        String email = email(body);
        String password = text(body, "password");
        String nickname = text(body, "nickname").strip();
        if (body.has("role")) {
            return invalid("role", "가입할 때 권한을 지정할 수 없습니다.");
        }
        if (body.has("status")) {
            return invalid("status", "가입할 때 이용 상태를 지정할 수 없습니다.");
        }
        if (!validEmail(email)) {
            return invalid("email", "이메일 주소를 확인해 주세요.");
        }
        String trimmed = password.strip();
        if (!validPassword(password) || trimmed.codePointCount(0, trimmed.length()) < 8) {
            return invalid("password", "비밀번호는 8자 이상, UTF-8 기준 72바이트 이하로 입력해 주세요.");
        }
        int length = nickname.codePointCount(0, nickname.length());
        if (length < 2 || length > 20 || !StandardCharsets.UTF_8.newEncoder().canEncode(nickname)
                || nickname.codePoints().anyMatch(Character::isISOControl)) {
            return invalid("nickname", "닉네임은 2~20자로 입력해 주세요.");
        }
        return ResponseEntity.status(201).body(auth.signup(email, password, nickname));
    }

    @PostMapping("/api/auth/login")
    ResponseEntity<?> login(@RequestBody JsonNode body) {
        String email = email(body);
        String password = text(body, "password");
        if (!validEmail(email)) {
            return invalid("email", "이메일 주소를 확인해 주세요.");
        }
        if (!validPassword(password)) {
            return invalid("password", "비밀번호를 확인해 주세요.");
        }
        var login = auth.login(email, password);
        if (login.isEmpty()) {
            return ResponseEntity.status(401).body(
                    new AuthError("INVALID_CREDENTIALS", "이메일 또는 비밀번호를 확인해 주세요.", null));
        }
        return ResponseEntity.ok(login.get());
    }

    @GetMapping("/api/auth/me")
    Profile me(@AuthenticationPrincipal Profile user) {
        return user;
    }

    @PatchMapping(value = "/api/auth/me/age-group", consumes = "application/json")
    ResponseEntity<?> updateAgeGroup(JwtAuthenticationToken authentication, @RequestBody byte[] json) {
        var body = JSON.readTree(json);
        var value = body.path("ageGroup");
        if (!body.isObject() || body.size() != 1
                || !(value.isNull() || (value.isString() && AGE_GROUPS.contains(value.asString())))) {
            return invalid("ageGroup", "연령대 구간을 선택하거나 null로 해제해 주세요.");
        }
        var token = authentication.getToken();
        var profile = auth.updateAgeGroup(Long.parseLong(token.getSubject()), token.getClaim("auth_version"),
                value.isNull() ? null : value.asString());
        if (profile.isEmpty()) {
            return ResponseEntity.status(401).header("WWW-Authenticate", "Bearer error=\"invalid_token\"")
                    .body(new AuthError("INVALID_TOKEN", "다시 로그인해 주세요.", null));
        }
        return ResponseEntity.ok(profile.get());
    }

    @GetMapping("/api/admin/verify")
    Map<String, Object> verify(@AuthenticationPrincipal Profile user) {
        return Map.of("authenticated", true, "adminEmail", user.email());
    }

    private static String text(JsonNode body, String name) {
        var value = body.path(name);
        return value.isString() ? value.asString() : "";
    }

    private static String email(JsonNode body) {
        return text(body, "email").strip().toLowerCase(Locale.ROOT);
    }

    private static boolean validEmail(String email) {
        return email.length() <= 254 && email.indexOf('@') <= 64 && EMAIL.matcher(email).matches();
    }

    private static boolean validPassword(String password) {
        return password.length() <= 72 && !password.isBlank() && !password.contains("\0")
                && StandardCharsets.UTF_8.newEncoder().canEncode(password)
                && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private static ResponseEntity<AuthError> invalid(String field, String message) {
        return ResponseEntity.badRequest().body(new AuthError("INVALID_PARAMETER", message, field));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, JacksonException.class})
    ResponseEntity<AuthError> malformed() {
        return invalid(null, "JSON 요청 본문을 확인해 주세요.");
    }

    @ExceptionHandler(DisabledException.class)
    ResponseEntity<AuthError> suspended() {
        return ResponseEntity.status(403).body(
                new AuthError("ACCOUNT_SUSPENDED", "이용이 정지된 계정입니다. 관리자에게 문의해 주세요.", null));
    }

    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<AuthError> duplicate() {
        return ResponseEntity.status(409).body(new AuthError("DUPLICATE_EMAIL", "이미 가입된 이메일입니다.", "email"));
    }
}
