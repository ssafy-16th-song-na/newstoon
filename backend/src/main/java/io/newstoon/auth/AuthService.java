package io.newstoon.auth;

import io.newstoon.persistence.UserMapper;
import io.newstoon.persistence.UserMapper.Profile;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

class AuthService {
    private final UserMapper users;
    private final AccessTokens tokens;
    private final PasswordEncoder passwords;
    private final String dummyHash;

    AuthService(UserMapper users, AccessTokens tokens, PasswordEncoder passwords) {
        this.users = users;
        this.tokens = tokens;
        this.passwords = passwords;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public Profile signup(String email, String password, String nickname) {
        // 이메일 중복은 동시 가입에도 적용되는 DB 고유 제약으로 판정한다. 권한은 DB 기본값 USER다.
        users.insert(email, passwords.encode(password), nickname);
        return users.findByEmail(email).orElseThrow().profile();
    }

    Optional<Login> login(String email, String password) {
        var account = users.findByEmail(email);
        // 미등록 이메일도 동일한 BCrypt 검증을 거친다.
        if (!passwords.matches(password, account.map(UserMapper.Account::passwordHash).orElse(dummyHash))) {
            return Optional.empty();
        }
        return account.map(user -> {
            // 비밀번호를 검증한 뒤에만 이용 정지 여부를 알린다.
            if (user.status() != UserMapper.Status.ACTIVE) {
                throw new DisabledException("이용이 정지된 계정입니다.");
            }
            var profile = user.profile();
            return new Login(tokens.issue(profile, user.authVersion(), Instant.now()), "Bearer",
                    AccessTokens.LIFETIME.toSeconds(), profile);
        });
    }

    @Transactional
    public Optional<Profile> updateAgeGroup(long userId, long authVersion, String ageGroup) {
        // 인증 직후 정지되거나 토큰이 무효화된 계정은 변경하지 않는다.
        if (users.updateAgeGroup(userId, authVersion, ageGroup) != 1) return Optional.empty();
        return users.findActiveProfile(userId, authVersion);
    }

    record Login(String accessToken, String tokenType, long expiresIn, Profile user) {
        @Override
        public String toString() {
            return "Login[userId=" + user.userId() + "]";
        }
    }
}
