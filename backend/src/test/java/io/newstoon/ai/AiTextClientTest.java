package io.newstoon.ai;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.EncodingType;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.EmptyUsage;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static io.newstoon.ai.AiException.Reason.*;
import static io.newstoon.ai.AiSettings.Purpose.*;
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
            var settings = AiSettingsTest.settings(options);
            var client = new AiTextClient();
            var newsClient = client.prepare(STORYBOARD, settings.text(STORYBOARD));
            var chatClient = client.prepare(CHAT, settings.text(CHAT));
            newsClient.call(List.of(new SystemMessage("JSON"), new UserMessage("기사")));
            chatClient.call(List.of(new UserMessage("질문")));
            client.prepare(STORYBOARD, settings.text(STORYBOARD)).call(List.of(new UserMessage("다음 기사")));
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
    void concurrentAttemptsOnOneRunSendOnlyOneRequest() throws Exception {
        try (var server = new Server(); var pool = Executors.newFixedThreadPool(2)) {
            var run = GenerationTestSupport.start(server.url(), Map.of("BASE_URL", server.url(),
                    "API_KEY", "sample-only", "MODEL", "mock-news"));
            var barrier = new CyclicBarrier(2);
            Callable<String> attempt = () -> {
                barrier.await(5, TimeUnit.SECONDS);
                try {
                    return run.requestStoryboard(List.of(new UserMessage("JSON")));
                } catch (AiException e) {
                    return e.reason().name();
                }
            };
            var results = pool.invokeAll(List.of(attempt, attempt));
            var responses = List.of(results.getFirst().get(), results.getLast().get());
            assertTrue(responses.contains("{}"));
            assertTrue(responses.contains(LIMIT_EXCEEDED.name()));
            assertEquals(1, server.calls.get());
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
            var client = new AiTextClient();
            var limited = client.prepare(CHAT, AiSettingsTest.settings(properties).text(CHAT));
            assertEquals(INPUT_LIMIT_EXCEEDED, assertThrows(AiException.class,
                    () -> limited.call(messages)).reason());
            assertEquals(0, server.calls.get());
            properties.put("NEWSTOON_CHAT_MAX_INPUT_TOKENS", String.valueOf(tokens));
            client.prepare(CHAT, AiSettingsTest.settings(properties).text(CHAT)).call(messages);
            assertEquals(1, server.calls.get());
            assertEquals(4, server.body.path("messages").size());
            for (int i = 0; i < messages.size(); i++) {
                assertEquals(messages.get(i).getText(), server.body.at("/messages/" + i + "/content").asString());
            }
        }
    }

    // AiTextClient는 아직 본문만 반환한다. 같은 Spring AI 버전에서 응답 메타데이터를 따로 검증한다.
    @ParameterizedTest
    @CsvSource({"17, 9, 26", "0, 0, 0", ", , "})
    void distinguishesReportedTokensFromMissingUsage(Integer input, Integer output, Integer total) throws IOException {
        var usage = input == null ? null : Map.of(
                "prompt_tokens", input, "completion_tokens", output, "total_tokens", total);
        try (var server = new Server("/gmsapi/api.openai.com/v1", usage)) {
            var options = OpenAiChatOptions.builder().baseUrl(server.url()).apiKey("sample-only")
                    .model("gpt-4.1-mini").maxTokens(2048).maxRetries(0)
                    .responseFormat(OpenAiChatModel.ResponseFormat.builder()
                            .type(OpenAiChatModel.ResponseFormat.Type.JSON_OBJECT).build()).build();
            var client = ChatClient.create(OpenAiChatModel.builder().options(options).build());
            var response = client.prompt().user("JSON 객체로 답하세요.").call().chatResponse();
            assertEquals(1, server.calls.get());
            assertNotNull(response);
            assertEquals("{}", response.getResult().getOutput().getText());
            var metadata = response.getMetadata().getUsage();
            if (usage == null) {
                assertInstanceOf(EmptyUsage.class, metadata);
            } else {
                assertFalse(metadata instanceof EmptyUsage);
                assertEquals(input, metadata.getPromptTokens());
                assertEquals(output, metadata.getCompletionTokens());
                assertEquals(total, metadata.getTotalTokens());
            }
        }
    }

    private static final class Server implements AutoCloseable {
        private final HttpServer http;
        private final String basePath;
        private final AtomicInteger calls = new AtomicInteger();
        private volatile String authorization;
        private volatile JsonNode body;

        Server() throws IOException {
            this("/v1", null);
        }

        Server(String basePath, Map<String, Integer> usage) throws IOException {
            this.basePath = basePath;
            var json = JsonMapper.builder().build();
            var completion = json.createObjectNode().put("id", "test").put("object", "chat.completion")
                    .put("created", 1).put("model", "sample");
            completion.putArray("choices").addObject().put("index", 0).put("finish_reason", "stop")
                    .putObject("message").put("role", "assistant").put("content", "{}");
            if (usage != null) {
                completion.set("usage", json.valueToTree(usage));
            }
            var response = json.writeValueAsBytes(completion);
            http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            http.createContext(basePath + "/chat/completions", exchange -> {
                try (exchange) {
                    calls.incrementAndGet();
                    authorization = exchange.getRequestHeaders().getFirst("Authorization");
                    body = json.readTree(exchange.getRequestBody().readAllBytes());
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, response.length);
                    exchange.getResponseBody().write(response);
                }
            });
            http.start();
        }

        String url() {
            return "http://127.0.0.1:" + http.getAddress().getPort() + basePath;
        }

        @Override
        public void close() {
            http.stop(0);
        }
    }
}
