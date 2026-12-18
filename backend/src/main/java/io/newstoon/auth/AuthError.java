package io.newstoon.auth;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

record AuthError(String code, String message, String field) {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    static AuthError tokenFailure(AuthenticationException error) {
        if (error.getCause() instanceof JwtValidationException validation
                && validation.getErrors().stream().anyMatch(e -> "token_expired".equals(e.getErrorCode()))) {
            return new AuthError("TOKEN_EXPIRED", "로그인이 만료됐습니다. 다시 로그인해 주세요.", null);
        }
        return new AuthError("INVALID_TOKEN", "인증 정보를 확인할 수 없습니다. 다시 로그인해 주세요.", null);
    }

    void send(HttpServletResponse response, int status) throws IOException {
        response.setStatus(status);
        if (status == 401) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE,
                    code.equals("AUTH_REQUIRED") ? "Bearer" : "Bearer error=\"invalid_token\"");
        }
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getOutputStream().write(JSON.writeValueAsBytes(this));
    }
}
