package io.newstoon.ai;

import com.sun.net.httpserver.HttpServer;
import io.newstoon.NewsToonApplication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static io.newstoon.ai.AiException.Reason.*;
import static io.newstoon.ai.GenerationPolicy.Mode.*;
import static io.newstoon.ai.GenerationTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class GenerationPolicyTest {
    private static final String GMS_URL = "https://gms.ssafy.io/gmsapi/api.openai.com/v1";

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void startsWithoutCredentialsOrScheduledJobs() {
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        try (var app = new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).web(WebApplicationType.NONE).bannerMode(Banner.Mode.OFF)
                .properties("logging.level.root=WARN", "spring.config.location=classpath:/,classpath:/config/").run()) {
            assertEquals(MOCK, app.getBean(GenerationPolicy.class).start(null).mode());
            assertEquals("false", app.getEnvironment().getProperty("spring.batch.job.enabled"));
            assertTrue(app.getBeansOfType(ScheduledAnnotationBeanPostProcessor.class).isEmpty());
        }
    }

    @Test
    void evenAnAdminWithAllSettingsMustExplicitlyChooseGms() {
        authenticate("ROLE_ADMIN");
        String url = "http://127.0.0.1:1/v1";
        var policy = new GenerationPolicy(AiSettingsTest.settings(options(url)), url);
        for (var mock : List.of(policy.start(null), policy.start(MOCK))) {
            assertEquals(MOCK, mock.mode());
            assertTrue(mock.publicationSource().isEmpty());
            assertFalse(mock.recordsGmsUsage());
            assertEquals(MODE_MISMATCH, assertThrows(AiException.class, mock::image).reason());
            assertEquals(MODE_MISMATCH, assertThrows(AiException.class,
                    () -> mock.requestStoryboard(List.of(new UserMessage("local")))).reason());
        }
        assertEquals(UNSUPPORTED_MODE, assertThrows(AiException.class, () -> policy.start(LOCAL)).reason());
        assertThrows(IllegalArgumentException.class, () -> GenerationPolicy.Mode.valueOf("PREGENERATED"));
    }

    @Test
    void authenticatedAdminAndServerOptInAreBothRequired() {
        var values = options(GMS_URL);
        assertDenied(ADMIN_REQUIRED, values);
        authenticate("ROLE_USER");
        assertDenied(ADMIN_REQUIRED, values);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.unauthenticated("admin", null));
        assertDenied(ADMIN_REQUIRED, values);
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "test", "guest", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        assertDenied(ADMIN_REQUIRED, values);
        authenticate("ROLE_ADMIN");
        values.remove("NEWSTOON_GMS_ENABLED");
        assertDenied(GMS_DISABLED, values);
        values.put("NEWSTOON_GMS_ENABLED", "yes");
        assertDenied(GMS_DISABLED, values);
        var keyOnly = Map.<String, Object>of("NEWSTOON_STORYBOARD_API_KEY", "test");
        assertEquals(MOCK, policy(keyOnly).start(null).mode());
        assertDenied(GMS_DISABLED, keyOnly);
    }

    @ParameterizedTest
    @ValueSource(strings = {"STORYBOARD_MODEL", "STORYBOARD_API_KEY", "IMAGE_MODEL", "IMAGE_API_KEY",
            "STORYBOARD_BASE_URL", "IMAGE_BASE_URL", "IMAGE_SIZES", "IMAGE_QUALITIES",
            "GMS_MAX_ARTICLES", "GMS_MAX_IMAGES"})
    void validatesBothStagesBeforeOpeningTheRun(String key) {
        authenticate("ROLE_ADMIN");
        var values = options(GMS_URL);
        values.remove("NEWSTOON_" + key);
        var expected = key.startsWith("GMS_") ? INVALID_RUN_LIMIT
                : key.endsWith("_MODEL") || key.endsWith("_API_KEY") ? MODEL_NOT_CONFIGURED : INVALID_CONFIGURATION;
        assertDenied(expected, values);
    }

    @Test
    void unresolvedRunLimitDoesNotExposePropertyValues() {
        authenticate("ROLE_ADMIN");
        var values = options(GMS_URL);
        values.put("NEWSTOON_GMS_MAX_IMAGES", "${sample-only}");
        assertDenied(INVALID_CONFIGURATION, values);
    }

    @Test
    void rejectsOutOfRangeOrAmbiguousLimits() {
        authenticate("ROLE_ADMIN");
        for (String key : List.of("GMS_MAX_ARTICLES", "GMS_MAX_IMAGES", "IMAGE_MAX_IMAGES")) {
            var values = options(GMS_URL);
            values.put("NEWSTOON_" + key, "2");
            assertDenied(INVALID_RUN_LIMIT, values);
        }
        for (String value : List.of("0", "5", "", "NaN")) {
            var values = options(GMS_URL);
            values.put("NEWSTOON_GMS_MAX_IMAGES", value);
            assertDenied(INVALID_RUN_LIMIT, values);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://api.openai.com/v1", "https://gms.ssafy.io.example.org/gmsapi/api.openai.com/v1",
            "https://gms.ssafy.io/gmsapi/api.openai.com/v1/chat/completions", "http://127.0.0.1:8080/v1"})
    void serverRequiresThePinnedGmsAddressForBothStages(String url) {
        authenticate("ROLE_ADMIN");
        for (String key : List.of("STORYBOARD", "IMAGE")) {
            var values = options(GMS_URL);
            values.put("NEWSTOON_" + key + "_BASE_URL", url);
            assertDenied(INVALID_CONFIGURATION, values);
        }
    }

    @Test
    void rejectedRunsNeverReachTransportAndFailedRunCannotRetry() throws IOException {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var calls = new AtomicInteger();
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                exchange.sendResponseHeaders(503, -1);
            }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/gmsapi/api.openai.com/v1";
            var values = options(url);
            var policy = new GenerationPolicy(AiSettingsTest.settings(values), url);
            assertEquals(ADMIN_REQUIRED, assertThrows(AiException.class, () -> policy.start(GMS)).reason());
            authenticate("ROLE_ADMIN");
            values.remove("NEWSTOON_IMAGE_API_KEY");
            assertEquals(MODEL_NOT_CONFIGURED, assertThrows(AiException.class, () -> policy.start(GMS)).reason());
            values.put("NEWSTOON_IMAGE_API_KEY", "test-image");
            values.put("NEWSTOON_STORYBOARD_MAX_INPUT_TOKENS", "100");
            var run = policy.start(GMS);
            assertEquals(GMS, run.mode());
            assertEquals(GenerationPolicy.Source.GMS, run.publicationSource().orElseThrow());
            assertTrue(run.recordsGmsUsage());
            run.image().checkRequest(1, "1024x1536", "low");
            assertEquals(0, calls.get());

            assertEquals(INPUT_LIMIT_EXCEEDED, assertThrows(AiException.class,
                    () -> run.requestStoryboard(List.of(new UserMessage("x".repeat(150))))).reason());
            assertEquals(0, calls.get());

            var input = new UserMessage("synthetic JSON");
            assertEquals(REQUEST_FAILED, assertThrows(AiException.class,
                    () -> run.requestStoryboard(List.of(input))).reason());
            assertEquals(LIMIT_EXCEEDED, assertThrows(AiException.class,
                    () -> run.requestStoryboard(List.of(input))).reason());
            SecurityContextHolder.clearContext();
            assertEquals(ADMIN_REQUIRED, assertThrows(AiException.class, () -> policy.start(GMS)).reason());
            assertEquals(1, calls.get());
        } finally {
            server.stop(0);
        }
    }

    private static GenerationPolicy policy(Map<String, Object> values) {
        return new GenerationPolicy(AiSettingsTest.settings(values));
    }

    private static void assertDenied(AiException.Reason reason, Map<String, Object> values) {
        var error = assertThrows(AiException.class, () -> policy(values).start(GMS));
        assertEquals(reason, error.reason());
        assertFalse(error.getMessage().contains("sample-only"));
        assertFalse(error.getMessage().contains("sample-image"));
        assertNull(error.getCause());
    }
}
