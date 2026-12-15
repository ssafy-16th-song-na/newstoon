package io.newstoon.ai;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.EncodingType;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static io.newstoon.ai.AiException.Reason.*;
import static io.newstoon.ai.AiSettings.Purpose.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class AiTextClientTest {
    @Test
    void requestsUseSeparateUrlsKeysAndExclusiveOutputParameters() throws IOException {
        try (var news = new Server(); var chat = new Server()) {
            Map<String, Object> options = Map.of(
                    "NEWSTOON_STORYBOARD_BASE_URL", news.url(), "NEWSTOON_STORYBOARD_API_KEY", "news-sample",
                    "NEWSTOON_STORYBOARD_MODEL", "news-model", "NEWSTOON_STORYBOARD_MAX_OUTPUT_TOKENS", "1100",
                    "NEWSTOON_CHAT_BASE_URL", chat.url(), "NEWSTOON_CHAT_API_KEY", "chat-sample",
                    "NEWSTOON_CHAT_MODEL", "chat-model", "NEWSTOON_CHAT_MAX_OUTPUT_TOKENS", "99",
                    "NEWSTOON_CHAT_OUTPUT_PARAMETER", "max_tokens");
            var client = new AiTextClient(AiSettingsTest.settings(options));
            client.call(STORYBOARD, List.of(new SystemMessage("JSON"), new UserMessage("기사")));
            client.call(CHAT, List.of(new UserMessage("질문")));
            client.call(STORYBOARD, List.of(new UserMessage("다음 기사")));
            assertEquals(2, news.calls.get());
            assertEquals("Bearer news-sample", news.authorization);
            assertEquals("news-model", news.body.path("model").asString());
            assertEquals("json_object", news.body.at("/response_format/type").asString());
            assertEquals(1100, news.body.path("max_completion_tokens").asInt());
            assertFalse(news.body.has("max_tokens"));
            assertEquals(1, chat.calls.get());
            assertEquals("Bearer chat-sample", chat.authorization);
            assertEquals("chat-model", chat.body.path("model").asString());
            assertEquals(99, chat.body.path("max_tokens").asInt());
            assertFalse(chat.body.has("max_completion_tokens"));
            assertFalse(chat.body.has("response_format"));
        }
    }

    @Test
    void countsRolesInstructionsHistoryAndQuestionBeforeSendingAnyText() throws IOException {
        try (var server = new Server()) {
            List<Message> messages = List.of(new SystemMessage("근거대로 답하기"), new UserMessage("이전 질문"),
                    new AssistantMessage("이전 답변"), new UserMessage("원문 <|endoftext|> 내용은?"));
            var encoding = Encodings.newLazyEncodingRegistry().getEncoding(EncodingType.O200K_BASE);
            int tokens = 3 + messages.stream().mapToInt(m -> 3 + encoding.countTokensOrdinary(m.getText())
                    + encoding.countTokensOrdinary(m.getMessageType().getValue())).sum();
            var properties = new HashMap<String, Object>();
            properties.put("NEWSTOON_CHAT_API_KEY", "chat-sample");
            properties.put("NEWSTOON_CHAT_BASE_URL", server.url());
            properties.put("NEWSTOON_CHAT_MODEL", "chat-model");
            properties.put("NEWSTOON_CHAT_ENCODING", "o200k_base");
            properties.put("NEWSTOON_CHAT_MAX_INPUT_TOKENS", String.valueOf(tokens - 1));
            var limited = new AiTextClient(AiSettingsTest.settings(properties));
            assertEquals(INPUT_LIMIT_EXCEEDED, assertThrows(AiException.class,
                    () -> limited.call(CHAT, messages)).reason());
            assertEquals(0, server.calls.get());
            properties.put("NEWSTOON_CHAT_MAX_INPUT_TOKENS", String.valueOf(tokens));
            new AiTextClient(AiSettingsTest.settings(properties)).call(CHAT, messages);
            assertEquals(1, server.calls.get());
            assertEquals(4, server.body.path("messages").size());
            for (int i = 0; i < messages.size(); i++) {
                assertEquals(messages.get(i).getText(), server.body.at("/messages/" + i + "/content").asString());
            }
        }
    }

    private static final class Server implements AutoCloseable {
        private final HttpServer http;
        private final AtomicInteger calls = new AtomicInteger();
        private volatile String authorization;
        private volatile JsonNode body;

        Server() throws IOException {
            http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            http.createContext("/v1/chat/completions", exchange -> {
                try (exchange) {
                    calls.incrementAndGet();
                    authorization = exchange.getRequestHeaders().getFirst("Authorization");
                    body = JsonMapper.builder().build().readTree(exchange.getRequestBody().readAllBytes());
                    var response = """
                            {"id":"test","object":"chat.completion","created":1,"model":"sample",
                             "choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant","content":"{}"}}]}
                            """.getBytes(UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, response.length);
                    exchange.getResponseBody().write(response);
                }
            });
            http.start();
        }

        String url() {
            return "http://127.0.0.1:" + http.getAddress().getPort() + "/v1";
        }

        @Override
        public void close() {
            http.stop(0);
        }
    }
}
