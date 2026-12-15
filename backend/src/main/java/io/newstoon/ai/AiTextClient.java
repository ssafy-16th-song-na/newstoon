package io.newstoon.ai;

import io.newstoon.ai.AiSettings.Purpose;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static io.newstoon.ai.AiException.Reason.*;

@Component
public final class AiTextClient {
    private final AiSettings settings;
    private final Map<Purpose, Client> clients = new ConcurrentHashMap<>();

    public AiTextClient(AiSettings settings) {
        this.settings = settings;
    }

    public String call(Purpose purpose, List<Message> messages) {
        Client client = clients.computeIfAbsent(purpose, this::create);
        var input = List.copyOf(messages);
        client.budget().checkMessages(input);
        try {
            return client.chat().prompt().messages(input).call().content();
        } catch (RuntimeException e) {
            // 공급자 오류와 예외 체인에 원문 또는 인증 정보가 들어올 수 있다.
            throw new AiException(REQUEST_FAILED, "AI 모델 요청에 실패했습니다.");
        }
    }

    private Client create(Purpose purpose) {
        var config = settings.text(purpose);
        var endpoint = config.endpoint();
        try {
            var options = OpenAiChatOptions.builder().baseUrl(endpoint.baseUrl()).apiKey(endpoint.apiKey())
                    .model(endpoint.model()).timeout(endpoint.timeout()).maxRetries(0);
            switch (config.outputParameter()) {
                case MAX_COMPLETION_TOKENS -> options.maxCompletionTokens(config.maxOutputTokens());
                case MAX_TOKENS -> options.maxTokens(config.maxOutputTokens());
            }
            if (purpose == Purpose.STORYBOARD) {
                options.responseFormat(OpenAiChatModel.ResponseFormat.builder()
                        .type(OpenAiChatModel.ResponseFormat.Type.JSON_OBJECT).build());
            }
            var model = OpenAiChatModel.builder().options(options.build()).build();
            return new Client(ChatClient.create(model), config.input());
        } catch (RuntimeException e) {
            throw new AiException(INVALID_CONFIGURATION, "AI 모델 연결 설정을 확인하세요.");
        }
    }

    private record Client(ChatClient chat, TokenBudget budget) { }
}
