package io.newstoon.ai;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SecretsConfigTest {
    @TempDir Path directory;

    // 서버, DB, 외부 클라이언트를 시작하지 않고 실제 Spring 설정 로더만 실행한다.
    static class Config { }

    private ConfigurableApplicationContext load(String profile, Path file, Map<String, Object> overrides) {
        var env = new StandardEnvironment();
        var sources = env.getPropertySources();
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        sources.replace(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, overrides));
        return new SpringApplicationBuilder(Config.class)
                .environment(env).web(WebApplicationType.NONE).bannerMode(Banner.Mode.OFF)
                .properties("logging.level.root=WARN")
                .run("--spring.config.location=classpath:/application.yml", "--spring.profiles.active=" + profile,
                        "--NEWSTOON_SECRETS_FILE=" + file.toAbsolutePath().toString().replace('\\', '/'));
    }

    @Test
    void emptyTemplateAndMissingFileKeepPaidFeaturesOff() {
        for (Path file : new Path[] { Path.of("config/application-secrets.example.yml"), directory.resolve("absent.yml") }) {
            try (var app = load("local", file, Map.of())) {
                var env = app.getEnvironment();
                for (String key : new String[] { "GMS_API_KEY", "POLICY_SERVICE_KEY", "STORYBOARD_API_KEY",
                        "IMAGE_API_KEY", "CHAT_API_KEY" }) {
                    assertTrue(env.getProperty("NEWSTOON_" + key, "").isEmpty(), key);
                }
                assertFalse(env.getProperty("NEWSTOON_GMS_ENABLED", Boolean.class, false));
                assertFalse(env.getProperty("NEWSTOON_CHAT_ENABLED", Boolean.class, false));
            }
        }
    }

    @Test
    void localTemplateConnectsBothServicesAndRespectsEnvironmentOverrides() throws IOException {
        Path file = directory.resolve("application-secrets.yml");
        Files.writeString(file, Files.readString(Path.of("config/application-secrets.example.yml"))
                .replace("NEWSTOON_GMS_API_KEY: \"\"", "NEWSTOON_GMS_API_KEY: demo-only")
                .replace("NEWSTOON_POLICY_SERVICE_KEY: \"\"", "NEWSTOON_POLICY_SERVICE_KEY: 'test%2Bkey%3D'"));
        try (var app = load("local", file, Map.of("NEWSTOON_CHAT_API_KEY", "chat-only"))) {
            var env = app.getEnvironment();
            var settings = new AiSettings(env);
            assertEquals("test%2Bkey%3D", env.getProperty("NEWSTOON_POLICY_SERVICE_KEY"));
            assertEquals("demo-only", settings.text(AiSettings.Purpose.STORYBOARD).endpoint().apiKey());
            assertEquals("demo-only", settings.image().endpoint().apiKey());
            assertEquals("chat-only", settings.text(AiSettings.Purpose.CHAT).endpoint().apiKey());
            assertFalse(new GmsChatClient(settings, env).isEnabled());
        }
        for (String profile : new String[] { "test", "prod" }) {
            try (var app = load(profile, file, Map.of())) {
                assertNull(app.getEnvironment().getProperty("NEWSTOON_POLICY_SERVICE_KEY"));
                assertNull(app.getEnvironment().getProperty("NEWSTOON_GMS_API_KEY"));
            }
        }
    }
}
