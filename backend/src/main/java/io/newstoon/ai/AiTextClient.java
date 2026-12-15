package io.newstoon.ai;

import io.newstoon.ai.AiSettings.Purpose;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import static io.newstoon.ai.AiException.Reason.*;

// 실제 네트워크 전송은 승인된 배치 실행이 보유한 클라이언트로만 노출한다.
final class AiTextClient {
    private final Map<Options, ChatClient> clients = new ConcurrentHashMap<>();

    Request prepare(Purpose purpose, AiSettings.Text config) {
        var options = new Options(purpose, config.endpoint(), config.maxOutputTokens(), config.outputParameter());
        return new Request(clients.computeIfAbsent(options, this::create), config.input(), config.endpoint().model());
    }

    private record Options(Purpose purpose, AiSettings.Endpoint endpoint, int maxOutputTokens,
                           AiSettings.OutputParameter outputParameter) { }

    private ChatClient create(Options config) {
        var endpoint = config.endpoint();
        try {
            var options = OpenAiChatOptions.builder().baseUrl(endpoint.baseUrl()).apiKey(endpoint.apiKey())
                    .model(endpoint.model()).timeout(endpoint.timeout()).maxRetries(0);
            switch (config.outputParameter()) {
                case MAX_COMPLETION_TOKENS -> options.maxCompletionTokens(config.maxOutputTokens());
                case MAX_TOKENS -> options.maxTokens(config.maxOutputTokens());
            }
            if (config.purpose() == Purpose.STORYBOARD) {
                options.responseFormat(OpenAiChatModel.ResponseFormat.builder()
                        .type(OpenAiChatModel.ResponseFormat.Type.JSON_OBJECT).build());
            }
            var model = OpenAiChatModel.builder().options(options.build()).build();
            return ChatClient.create(model);
        } catch (RuntimeException e) {
            throw new AiException(INVALID_CONFIGURATION, "AI 모델 연결 설정을 확인하세요.");
        }
    }

    // ChatClient는 재사용하지만 한 번 준비한 요청은 전송 실패 후에도 재사용하지 않는다.
    static final class Request {
        private final ChatClient chat;
        private final TokenBudget budget;
        private final String model;
        private final AtomicBoolean sent = new AtomicBoolean();

        private Request(ChatClient chat, TokenBudget budget, String model) {
            this.chat = chat;
            this.budget = budget;
            this.model = model;
        }

        String model() {
            return model;
        }

        ChatResponse call(List<Message> messages, Runnable beforeSend) {
            var input = List.copyOf(messages);
            budget.checkMessages(input);
            if (!sent.compareAndSet(false, true)) {
                throw new AiException(LIMIT_EXCEEDED, "같은 실행에서 텍스트를 다시 요청할 수 없습니다.");
            }
            var prompt = chat.prompt().messages(input);
            beforeSend.run();
            try {
                return prompt.call().chatResponse();
            } catch (RuntimeException e) {
                // 공급자 오류와 예외 체인에 원문 또는 인증 정보가 들어올 수 있다.
                throw new AiException(REQUEST_FAILED, "AI 모델 요청에 실패했습니다.");
            }
        }
    }
}
