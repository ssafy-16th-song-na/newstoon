package io.newstoon.storyboard;

import io.newstoon.collection.ArticleDecision;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

import static io.newstoon.storyboard.StoryboardException.Reason.*;

@Service
public class StoryboardGenerator {
    private final StoryboardContract contract = new StoryboardContract();
    private final ChatClient client;

    StoryboardGenerator(@Value("${NEWSTOON_STORYBOARD_API_KEY:}") String apiKey,
                        @Value("${NEWSTOON_STORYBOARD_MODEL:}") String model,
                        @Value("${NEWSTOON_STORYBOARD_BASE_URL:https://api.openai.com/v1}") String baseUrl) {
        if (apiKey.isBlank() || model.isBlank()) {
            client = null;
            return;
        }
        var options = OpenAiChatOptions.builder()
                .baseUrl(baseUrl).apiKey(apiKey).model(model)
                .timeout(Duration.ofSeconds(60)).maxRetries(0)
                .responseFormat(OpenAiChatModel.ResponseFormat.builder()
                        .type(OpenAiChatModel.ResponseFormat.Type.JSON_OBJECT).build())
                .build();
        client = ChatClient.create(OpenAiChatModel.builder().options(options).build());
    }

    public StoryboardDocument generate(ArticleDecision decision, String styleKey, List<String> characterIds) {
        var request = contract.presets().request(decision, styleKey, characterIds);
        String input = contract.requestJson(request);
        if (client == null) {
            throw new StoryboardException(MODEL_NOT_CONFIGURED, "대본 생성 모델과 API 키 설정이 필요합니다.");
        }
        String response;
        try {
            response = client.prompt()
                    .messages(new SystemMessage(contract.systemPrompt()), new UserMessage(input))
                    .call().content();
        } catch (RuntimeException e) {
            // 공급자의 예외에 원문이나 인증 정보가 포함될 수 있다.
            throw new StoryboardException(REQUEST_FAILED, "대본 생성 요청에 실패했습니다.");
        }
        return contract.parse(request, response);
    }
}
