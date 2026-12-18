package io.newstoon.auth;

import io.newstoon.persistence.UserMapper;
import io.newstoon.persistence.UserMapper.Profile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import javax.crypto.KeyGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

final class AccessTokens {
    static final Duration LIFETIME = Duration.ofMinutes(30);
    private static final String ISSUER = "https://newstoon.local";
    private static final String AUDIENCE = "newstoon-api";
    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final UserMapper users;

    AccessTokens(UserMapper users) throws NoSuchAlgorithmException {
        this.users = users;
        // 단일 로컬 서버의 수명 동안만 키를 유지한다. 재기동하면 이전 토큰은 무효다.
        var generator = KeyGenerator.getInstance("HmacSHA256");
        generator.init(256);
        var key = generator.generateKey();
        encoder = NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build();
        var verifier = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        verifier.setJwtValidator(JwtValidators.createDefaultWithValidators(
                new JwtIssuerValidator(ISSUER), new JwtAudienceValidator(AUDIENCE),
                new JwtClaimValidator<String>("sub", id -> id != null && id.matches("[1-9][0-9]{0,18}")),
                // 기본 시계 오차 허용과 관계없이 exp가 지나면 즉시 재로그인을 요구한다.
                jwt -> {
                    if (jwt.getExpiresAt() == null) {
                        return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
                    }
                    return jwt.getExpiresAt().isAfter(Instant.now())
                            ? OAuth2TokenValidatorResult.success()
                            : OAuth2TokenValidatorResult.failure(new OAuth2Error("token_expired"));
                }));
        decoder = verifier;
    }

    JwtDecoder decoder() {
        return decoder;
    }

    String issue(Profile user, long authVersion, Instant issuedAt) {
        Instant start = issuedAt.truncatedTo(ChronoUnit.SECONDS);
        var claims = JwtClaimsSet.builder().issuer(ISSUER).audience(List.of(AUDIENCE))
                .subject(user.userId()).claim("role", user.role()).claim("auth_version", authVersion)
                .issuedAt(start).expiresAt(start.plus(LIFETIME)).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    JwtAuthenticationToken authenticate(Jwt jwt) {
        long id;
        try {
            id = Long.parseLong(jwt.getSubject());
        } catch (NumberFormatException ex) {
            throw new InvalidBearerTokenException("회원 ID를 확인할 수 없습니다.");
        }
        // 토큰 발급과 정지가 같은 초에 일어나도 상태 변경 이전의 토큰을 거절한다.
        if (!(jwt.getClaim("auth_version") instanceof Long version)) {
            throw new InvalidBearerTokenException("다시 로그인해 주세요.");
        }
        var profile = users.findActiveProfile(id, version)
                .filter(user -> user.role().equals(jwt.getClaimAsString("role")))
                .orElseThrow(() -> new InvalidBearerTokenException("다시 로그인해 주세요."));
        return new JwtAuthenticationToken(jwt, profile,
                List.of(new SimpleGrantedAuthority("ROLE_" + profile.role())));
    }
}
