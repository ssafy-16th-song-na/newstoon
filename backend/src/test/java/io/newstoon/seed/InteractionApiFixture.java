package io.newstoon.seed;

import io.newstoon.NewsToonApplication;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.Banner;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

import static io.newstoon.seed.SeedExample.JSON;
import static org.junit.jupiter.api.Assertions.assertEquals;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class InteractionApiFixture {
    static final String TOONS = "/api/toons/";
    ConfigurableApplicationContext app;
    JdbcTemplate db;
    HttpClient http;
    URI base;
    Path uploads;
    String policy;
    String global;
    String first;
    String second;

    String[] extraSettings() throws Exception {
        return new String[0];
    }

    @BeforeAll
    void start(@TempDir Path temp) throws Exception {
        startServer(temp, 0, null);
    }

    void startServer(Path temp, int port, Path input) throws Exception {
        uploads = temp.resolve("uploads");
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        app = new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).bannerMode(Banner.Mode.OFF)
                .properties(extraSettings())
                .properties("logging.level.root=WARN", "spring.config.location=classpath:/,classpath:/config/")
                .run("--server.address=127.0.0.1", "--server.port=" + port, "--NEWSTOON_UPLOAD_ROOT=" + uploads);
        db = app.getBean(JdbcTemplate.class);
        base = URI.create("http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port"));
        http = HttpClient.newHttpClient();

        db.execute("ALTER TABLE newstoon ALTER COLUMN toon_id RESTART WITH 9007199254740993");
        if (input == null) {
            input = temp.resolve("seed");
            SeedExample.policy(input, "1");
            SeedExample.global(input);
        }
        var report = app.getBean(SeedImporter.class).run(input);
        assertEquals(2, report.count(SeedImporter.Status.IMPORTED), report::summary);
        policy = db.queryForObject("SELECT toon_id FROM newstoon WHERE category='POLICY'", String.class);
        global = db.queryForObject("SELECT toon_id FROM newstoon WHERE category='GLOBAL'", String.class);
        first = register("first");
        second = register("second");
    }

    @AfterAll
    void stop() {
        if (http != null) http.close();
        if (app != null) app.close();
    }

    String register(String name) throws Exception {
        String body = JSON.writeValueAsString(Map.of("email", name + "@example.org",
                "password", "local-test-only", "nickname", name));
        send("/api/auth/signup", null, body, 201);
        return send("/api/auth/login", null, body, 200).get("accessToken").asString();
    }

    HttpRequest.Builder request(String path, String token) {
        var request = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(20));
        if (token != null) request.header("Authorization", "Bearer " + token);
        return request;
    }

    JsonNode send(String path, String token, String body, int expected) throws Exception {
        var request = request(path, token);
        if (body != null) {
            request.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        }
        var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, response.statusCode(), path);
        return JSON.readTree(response.body());
    }
}
