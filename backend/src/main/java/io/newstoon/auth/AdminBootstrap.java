package io.newstoon.auth;

import io.newstoon.persistence.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.core.env.Environment;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * NEWSTOON_ADMIN_EMAIL과 NEWSTOON_ADMIN_PASSWORD가 모두 설정된 경우에만
 * 최초 기동 시 관리자 계정을 생성한다. 기존 계정의 권한과 암호는 변경하지 않는다.
 */
@Component
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
final class AdminBootstrap implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);
    private static final Pattern EMAIL = Pattern.compile(
            "[a-z0-9_+%'-]+(?:\\.[a-z0-9_+%'-]+)*@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?"
                    + "(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+");

    private final Environment environment;
    private final UserMapper users;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();

    AdminBootstrap(Environment environment, UserMapper users) {
        this.environment = environment;
        this.users = users;
    }

    @Override
    public void run(ApplicationArguments args) {
        String rawEmail = environment.getProperty("NEWSTOON_ADMIN_EMAIL", "");
        String password = environment.getProperty("NEWSTOON_ADMIN_PASSWORD", "");
        boolean hasEmail = !rawEmail.isBlank();
        boolean hasPassword = !password.isBlank();
        if (!hasEmail && !hasPassword) {
            return;
        }
        if (!hasEmail || !hasPassword) {
            throw new IllegalStateException(
                    "NEWSTOON_ADMIN_EMAIL과 NEWSTOON_ADMIN_PASSWORD는 함께 설정해야 합니다.");
        }

        String email = rawEmail.strip().toLowerCase(Locale.ROOT);
        if (!validEmail(email)) {
            throw new IllegalStateException("NEWSTOON_ADMIN_EMAIL 형식을 확인해 주세요.");
        }
        String trimmedPassword = password.strip();
        if (!validPassword(password) || trimmedPassword.codePointCount(0, trimmedPassword.length()) < 8) {
            throw new IllegalStateException(
                    "NEWSTOON_ADMIN_PASSWORD는 8자 이상, UTF-8 기준 72바이트 이하로 설정해 주세요.");
        }

        String nickname = environment.getProperty("NEWSTOON_ADMIN_NICKNAME", "관리자").strip();
        int nicknameLength = nickname.codePointCount(0, nickname.length());
        if (nicknameLength < 2 || nicknameLength > 20
                || !StandardCharsets.UTF_8.newEncoder().canEncode(nickname)
                || nickname.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalStateException("NEWSTOON_ADMIN_NICKNAME은 2~20자로 설정해 주세요.");
        }

        if (users.findByEmail(email).isPresent()) {
            return;
        }
        try {
            users.insertAdmin(email, passwords.encode(password), nickname);
            log.info("초기 관리자 계정을 생성했습니다: {}", email);
        } catch (DuplicateKeyException ignored) {
            // 동시 기동으로 이미 생성된 경우 기존 계정을 유지한다.
        }
    }

    private static boolean validEmail(String email) {
        int at = email.indexOf('@');
        return email.length() <= 254 && at > 0 && at <= 64 && EMAIL.matcher(email).matches();
    }

    private static boolean validPassword(String password) {
        return !password.isEmpty()
                && StandardCharsets.UTF_8.newEncoder().canEncode(password)
                && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}
