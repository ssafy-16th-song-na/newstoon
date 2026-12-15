package io.newstoon.ai;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.newstoon.ai.AiException.Reason.*;
import static io.newstoon.ai.AiSettings.Purpose.*;
import static org.junit.jupiter.api.Assertions.*;

class AiSettingsTest {
    private final Map<String, Object> properties = new HashMap<>();

    static AiSettings settings(Map<String, Object> options) {
        var env = new StandardEnvironment();
        var sources = env.getPropertySources();
        sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        sources.addFirst(new SystemEnvironmentPropertySource("test", options));
        return new AiSettings(env);
    }

    @Test
    void credentialsAndInvalidOptionsStayLocalToTheirPurpose() {
        properties.put("NEWSTOON_STORYBOARD_API_KEY", "secret-test-key");
        properties.put("NEWSTOON_STORYBOARD_MODEL", "news");
        properties.put("NEWSTOON_CHAT_MODEL", "chat");
        properties.put("NEWSTOON_IMAGE_API_KEY", "sample-image");
        properties.put("NEWSTOON_IMAGE_MODEL", "img");
        properties.put("NEWSTOON_IMAGE_TIMEOUT_SECONDS", "wrong");
        var config = settings(properties);
        var endpoint = config.text(STORYBOARD).endpoint();
        assertEquals("https://api.openai.com/v1", endpoint.baseUrl());
        assertEquals(AiSettings.Provider.OPENAI, endpoint.provider());
        assertEquals(Duration.ofSeconds(60), endpoint.timeout());
        assertFalse(config.text(STORYBOARD).toString().contains("secret-test-key"));
        var serialized = JsonMapper.builder().build().valueToTree(endpoint);
        assertFalse(serialized.has("apiKey"));
        assertFalse(serialized.toString().contains("secret-test-key"));
        assertEquals(MODEL_NOT_CONFIGURED, assertThrows(AiException.class, () -> config.text(CHAT)).reason());
        assertEquals(INVALID_CONFIGURATION, assertThrows(AiException.class, config::image).reason());
        assertEquals(MODEL_NOT_CONFIGURED, assertThrows(AiException.class, config::embedding).reason());
        assertEquals(UNSUPPORTED_OPTION, assertThrows(AiException.class, () -> config.text(IMAGE)).reason());
    }

    @Test
    void permitsOnlyConfiguredImageOptionsAndLimitsEmbeddingPerParagraph() {
        properties.put("NEWSTOON_IMAGE_API_KEY", "image-test");
        properties.put("NEWSTOON_IMAGE_MODEL", "image-model");
        properties.put("NEWSTOON_IMAGE_TIMEOUT_SECONDS", "85");
        properties.put("NEWSTOON_IMAGE_SIZES", "1024x1536, 1024x1024");
        properties.put("NEWSTOON_IMAGE_QUALITIES", "low,high");
        properties.put("NEWSTOON_EMBEDDING_API_KEY", "embedding-test");
        properties.put("NEWSTOON_EMBEDDING_MODEL", "text-embedding-3-small");
        properties.put("NEWSTOON_EMBEDDING_MAX_INPUT_TOKENS", "1");
        properties.put("NEWSTOON_EMBEDDING_MAX_BATCH_SIZE", "2");
        var settings = settings(properties);
        var image = settings.image();
        var embedding = settings.embedding();

        assertEquals(Duration.ofSeconds(85), image.endpoint().timeout());
        assertEquals("image-model", image.endpoint().model());
        assertEquals("embedding-test", embedding.endpoint().apiKey());
        assertEquals(Duration.ofSeconds(60), embedding.endpoint().timeout());
        image.checkRequest(1, "1024x1536", "high");
        assertThrows(AiException.class, () -> image.checkRequest(2, "1024x1536", "high"));
        assertThrows(AiException.class, () -> image.checkRequest(1, "1x1", "high"));
        assertThrows(AiException.class, () -> image.checkRequest(1, "1024x1536", "unsupported"));
        embedding.checkRequest(List.of("hello", "world"));
        assertThrows(AiException.class, () -> embedding.checkRequest(List.of(" ")));
        assertEquals(INPUT_LIMIT_EXCEEDED, assertThrows(AiException.class,
                () -> embedding.checkRequest(List.of("hello", "hello world"))).reason());
        assertEquals(UNSUPPORTED_OPTION, assertThrows(AiException.class,
                () -> embedding.checkRequest(List.of("a", "b", "c"))).reason());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0", "overflow", "2147483648"})
    void rejectsInvalidNumericSettingsWithoutExposingValues(String value) {
        var config = settings(Map.of("NEWSTOON_CHAT_API_KEY", "sample", "NEWSTOON_CHAT_MODEL", "chat",
                "NEWSTOON_CHAT_MAX_OUTPUT_TOKENS", value));
        var failure = assertThrows(AiException.class, () -> config.text(CHAT));
        assertEquals(INVALID_CONFIGURATION, failure.reason());
        assertNull(failure.getCause());
    }

    @Test
    void incompatibleProviderNeverFallsBackToDefaultUrlOrLeaksTheUrl() {
        properties.put("NEWSTOON_CHAT_API_KEY", "sample");
        properties.put("NEWSTOON_CHAT_MODEL", "chat");
        properties.put("NEWSTOON_CHAT_PROVIDER", "OPENAI_COMPATIBLE");
        assertEquals(INVALID_CONFIGURATION, assertThrows(AiException.class, () -> settings(properties).text(CHAT)).reason());
        for (String url : List.of("http://not-local.example", "https://user:secret@example.org",
                "https://example.org/?token=secret", "not a URL")) {
            properties.put("NEWSTOON_CHAT_BASE_URL", url);
            var failure = assertThrows(AiException.class, () -> settings(properties).text(CHAT));
            assertEquals(INVALID_CONFIGURATION, failure.reason());
            assertFalse(failure.getMessage().contains(url));
            assertNull(failure.getCause());
        }
    }

    @Test
    void rejectsEmptyMessagesAndInvalidPurposeSpecificOptions() {
        properties.put("NEWSTOON_CHAT_API_KEY", "sample");
        properties.put("NEWSTOON_CHAT_MODEL", "chat");
        properties.put("NEWSTOON_IMAGE_API_KEY", "image-test");
        properties.put("NEWSTOON_IMAGE_MODEL", "img");
        properties.put("NEWSTOON_IMAGE_MAX_OUTPUT_TOKENS", "100");
        properties.put("NEWSTOON_EMBEDDING_MODEL", "embedding");
        properties.put("NEWSTOON_EMBEDDING_API_KEY", "embedding-test");
        properties.put("NEWSTOON_EMBEDDING_QUALITIES", "high");
        var config = settings(properties);
        assertEquals(UNSUPPORTED_OPTION, assertThrows(AiException.class, config::image).reason());
        assertEquals(UNSUPPORTED_OPTION, assertThrows(AiException.class, config::embedding).reason());
        assertEquals(UNSUPPORTED_OPTION, assertThrows(AiException.class,
                () -> config.text(CHAT).input().checkMessages(List.of())).reason());
    }

    @Test
    void contextReservesRoomForOutputAndUnknownAliasCountsUtf8Bytes() {
        // hello 5바이트, user 4바이트, 메시지 및 응답 시작 6토큰
        var budget = TokenBudget.forModel("custom-alias", "AUTO", 100, 25, 10);
        budget.checkMessages(List.of(new UserMessage("hello")));
        assertEquals(INPUT_LIMIT_EXCEEDED, assertThrows(AiException.class,
                () -> budget.checkMessages(List.of(new UserMessage("hello!")))).reason());
        assertEquals(INPUT_LIMIT_EXCEEDED, assertThrows(AiException.class,
                () -> budget.checkMessages(List.of(new UserMessage("한글")))).reason());
        assertEquals(INVALID_CONFIGURATION, assertThrows(AiException.class,
                () -> TokenBudget.forModel("gpt-4", "AUTO", 100, 10000, 8192)).reason());
    }
}
