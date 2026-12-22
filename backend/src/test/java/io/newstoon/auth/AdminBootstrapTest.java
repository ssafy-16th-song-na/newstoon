package io.newstoon.auth;

import io.newstoon.NewsToonApplication;
import io.newstoon.persistence.UserMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.Banner;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AdminBootstrapTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void createsAdminAccountWhenEnvVarsAreConfigured() throws Exception {
        var env = cleanEnv();
        try (var app = new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).bannerMode(Banner.Mode.OFF)
                .properties(
                        "logging.level.root=WARN",
                        "spring.config.location=classpath:/,classpath:/config/",
                        "NEWSTOON_ADMIN_EMAIL=admin@admin.com",
                        "NEWSTOON_ADMIN_PASSWORD=admin1234",
                        "NEWSTOON_ADMIN_NICKNAME=관리자")
                .run("--server.port=0");
             var http = HttpClient.newHttpClient()) {

            var users = app.getBean(UserMapper.class);
            var account = users.findByEmail("admin@admin.com").orElseThrow();
            assertEquals("ADMIN", account.role());
            assertEquals("관리자", account.nickname());
            assertEquals(UserMapper.Status.ACTIVE, account.status());
            assertTrue(new BCryptPasswordEncoder().matches("admin1234", account.passwordHash()));

            var base = URI.create("http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port"));
            var loginReq = HttpRequest.newBuilder(base.resolve("/api/auth/login"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            JSON.writeValueAsString(Map.of("email", "admin@admin.com", "password", "admin1234"))))
                    .build();
            var loginRes = http.send(loginReq, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, loginRes.statusCode());
            var token = JSON.readTree(loginRes.body()).path("accessToken").asString();

            var verifyReq = HttpRequest.newBuilder(base.resolve("/api/admin/verify"))
                    .header("Authorization", "Bearer " + token)
                    .GET().build();
            var verifyRes = http.send(verifyReq, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, verifyRes.statusCode());
            var verifyBody = JSON.readTree(verifyRes.body());
            assertTrue(verifyBody.path("authenticated").asBoolean());
            assertEquals("admin@admin.com", verifyBody.path("adminEmail").asString());

            // 이미 존재하는 계정은 다시 실행해도 덮어쓰지 않는다.
            var bootstrap = app.getBean(AdminBootstrap.class);
            bootstrap.run(null);
            assertEquals(account.passwordHash(), users.findByEmail("admin@admin.com").orElseThrow().passwordHash());
        }
    }

    @Test
    void doesNothingWhenAdminEnvVarsAreAbsent() {
        var env = cleanEnv();
        try (var app = new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).bannerMode(Banner.Mode.OFF)
                .properties(
                        "logging.level.root=WARN",
                        "spring.config.location=classpath:/,classpath:/config/")
                .run("--server.port=0")) {
            var users = app.getBean(UserMapper.class);
            assertTrue(users.findByEmail("admin@admin.com").isEmpty());
        }
    }

    private static StandardEnvironment cleanEnv() {
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        return env;
    }
}
