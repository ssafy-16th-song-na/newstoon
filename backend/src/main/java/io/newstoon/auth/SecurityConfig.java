package io.newstoon.auth;

import io.newstoon.persistence.UserMapper;
import jakarta.servlet.DispatcherType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

import java.security.NoSuchAlgorithmException;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class SecurityConfig {
    private static final String[] PUBLIC_READS = {
            "/api/toons/{toonId}/chat/suggestions",
            "/api/toons", "/api/toons/", "/api/toons/{toonId}", "/api/toons/{toonId}/comments", "/api/toons/{toonId}/poll",
            "/images/toons/*/*", "/api/styles", "/api/toons/{toonId}/variants", "/images/variants/*/*",
            "/api/notices", "/api/notices/", "/api/notices/{noticeId}"
    };

    @Bean
    AccessTokens accessTokens(UserMapper users) throws NoSuchAlgorithmException {
        return new AccessTokens(users);
    }

    @Bean
    AuthService authService(UserMapper users, AccessTokens tokens) {
        return new AuthService(users, tokens, new BCryptPasswordEncoder());
    }

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, AccessTokens tokens) {
        return http
                // 브라우저가 자동 첨부하는 쿠키·세션 인증 없이 Authorization 헤더만 사용한다.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .logout(logout -> logout.disable())
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/signup", "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/toons/{toonId}/chat",
                                "/api/toons/{toonId}/view-events").permitAll()
                        .requestMatchers(HttpMethod.GET, PUBLIC_READS).permitAll()
                        .requestMatchers(HttpMethod.HEAD, PUBLIC_READS).permitAll()
                        .requestMatchers("/api/admin/**", "/api/batch/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((req, res, error) ->
                                new AuthError("AUTH_REQUIRED", "로그인이 필요합니다.", null).send(res, 401))
                        .accessDeniedHandler((req, res, error) ->
                                new AuthError("ACCESS_DENIED", "접근 권한이 없습니다.", null).send(res, 403)))
                .oauth2ResourceServer(server -> server
                        .jwt(jwt -> jwt.decoder(tokens.decoder()).jwtAuthenticationConverter(tokens::authenticate))
                        .authenticationEntryPoint((req, res, error) -> AuthError.tokenFailure(error).send(res, 401)))
                .build();
    }
}
