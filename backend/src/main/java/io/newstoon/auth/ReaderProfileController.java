package io.newstoon.auth;

import io.newstoon.feed.FeedService;
import io.newstoon.persistence.ReaderProfileMapper;
import io.newstoon.persistence.ReaderProfileMapper.Info;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/users/me")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class ReaderProfileController {
    private final ReaderProfileMapper profiles;
    private final FeedService feed;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private static final Set<String> CATEGORIES = Set.of("POLICY", "ECONOMY", "IT", "SOCIETY", "GLOBAL");

    ReaderProfileController(ReaderProfileMapper profiles, FeedService feed) {
        this.profiles = profiles;
        this.feed = feed;
    }

    @GetMapping("/profile")
    public ResponseEntity<?> read(JwtAuthenticationToken auth) {
        long id = Long.parseLong(auth.getToken().getSubject());
        var row = profiles.read(id, auth.getToken().getClaim("auth_version"));
        if (row.isEmpty()) return unauthorized();
        var p = row.get();
        var visible = new HashMap<String, Boolean>();
        java.util.function.Predicate<String> published = key ->
                visible.computeIfAbsent(key, k -> feed.isPublished(Long.parseLong(k)));
        return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore()).body(Map.of(
                "name", p.name(), "nickname", p.nickname(), "phone", p.phone(), "gender", p.gender(),
                "bio", p.bio(), "noticePushOptIn", p.noticePushOptIn(), "marketingEmailOptIn", p.marketingEmailOptIn(),
                "preferredCategories", p.categories().isEmpty() ? List.of() : List.of(p.categories().split(",")),
                "likedIds", profiles.likes(id).stream().filter(published).toList(),
                "comments", profiles.comments(id).stream().filter(c -> published.test(c.toonId())).toList()));
    }

    @PatchMapping("/profile")
    @Transactional
    public ResponseEntity<?> save(JwtAuthenticationToken auth, @RequestBody JsonNode body) {
        var categories = body.path("preferredCategories");
        if (!body.isObject() || body.size() != 8 || !categories.isArray() || categories.size() > CATEGORIES.size()
                || !body.path("noticePushOptIn").isBoolean() || !body.path("marketingEmailOptIn").isBoolean()) {
            return invalid("프로필 입력 항목을 확인해 주세요.");
        }
        var selected = new LinkedHashSet<String>();
        for (var item : categories) {
            if (!item.isString() || !CATEGORIES.contains(item.asString()) || !selected.add(item.asString())) {
                return invalid("관심 분야를 다시 선택해 주세요.");
            }
        }
        for (var key : List.of("name", "nickname", "gender", "phone", "bio")) {
            if (!body.path(key).isString()) return invalid("프로필 항목을 확인해 주세요.");
        }
        var name = body.get("name").asString().strip();
        var nickname = body.get("nickname").asString().strip();
        var phone = body.get("phone").asString().strip();
        var gender = body.get("gender").asString();
        var bio = body.get("bio").asString().strip();
        if (!validText(name, 2, 30) || !validText(nickname, 2, 20) || !validText(bio, 0, 80)
                || !phone.matches("[0-9+ ()-]{0,20}") || !Set.of("MALE", "FEMALE", "UNSPECIFIED").contains(gender)) {
            return invalid("이름, 닉네임, 연락처 및 소개 입력 형식을 확인해 주세요.");
        }
        var info = new Info(name, nickname, phone, gender, bio, String.join(",", selected),
                body.get("noticePushOptIn").asBoolean(), body.get("marketingEmailOptIn").asBoolean());
        long id = Long.parseLong(auth.getToken().getSubject());
        if (profiles.save(id, auth.getToken().getClaim("auth_version"), info) != 1) return unauthorized();
        return read(auth);
    }

    private static boolean validText(String text, int min, int max) {
        int n = text.codePointCount(0, text.length());
        return n >= min && n <= max && text.codePoints().noneMatch(Character::isISOControl)
                && java.nio.charset.StandardCharsets.UTF_8.newEncoder().canEncode(text);
    }

    @PostMapping("/password")
    @Transactional
    public ResponseEntity<?> password(JwtAuthenticationToken auth, @RequestBody JsonNode body) {
        if (body.size() != 2 || !body.path("currentPassword").isString() || !body.path("newPassword").isString()) {
            return invalid("비밀번호 입력을 확인해 주세요.");
        }
        var next = body.get("newPassword").asString();
        var trimmed = next.strip();
        if (!AuthController.validPassword(next) || trimmed.codePointCount(0, trimmed.length()) < 8) {
            return invalid("새 비밀번호는 8자 이상, UTF-8 기준 72바이트 이하로 입력해 주세요.");
        }
        return confirm(auth, body.get("currentPassword").asString(), next);
    }

    @DeleteMapping("/account")
    @Transactional
    public ResponseEntity<?> withdraw(JwtAuthenticationToken auth, @RequestBody JsonNode body) {
        if (body.size() != 1 || !body.path("password").isString()) return invalid("현재 비밀번호를 입력해 주세요.");
        return confirm(auth, body.get("password").asString(), null);
    }

    private ResponseEntity<?> confirm(JwtAuthenticationToken auth, String current, String next) {
        long id = Long.parseLong(auth.getToken().getSubject());
        long version = auth.getToken().getClaim("auth_version");
        var stored = profiles.lockPassword(id, version);
        if (stored.isEmpty()) return unauthorized();
        if (!AuthController.validPassword(current) || !encoder.matches(current, stored.get())) {
            return invalid("현재 비밀번호를 확인해 주세요.");
        }
        if (current.equals(next)) return invalid("기존과 다른 비밀번호를 입력해 주세요.");
        int changed = next == null ? profiles.withdraw(id, version) : profiles.change(id, version, encoder.encode(next));
        return changed == 1 ? ResponseEntity.ok(Map.of("success", true)) : unauthorized();
    }

    private static ResponseEntity<?> invalid(String message) {
        return ResponseEntity.badRequest().body(Map.of("message", message));
    }

    private static ResponseEntity<?> unauthorized() {
        return ResponseEntity.status(401).body(Map.of("message", "다시 로그인해 주세요."));
    }
}
