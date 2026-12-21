package io.newstoon.ai;

import org.springframework.ai.chat.messages.Message;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.List;

import static io.newstoon.ai.AiException.Reason.GMS_DISABLED;
import static io.newstoon.ai.AiException.Reason.REQUEST_FAILED;
import static io.newstoon.ai.AiSettings.Purpose.CHAT;

/** 기사별 RAG 질의응답용 GMS 텍스트 호출 클라이언트. NEWSTOON_CHAT_ENABLED=true일 때만 활성화된다. */
@Component
public class GmsChatClient {
    private final AiSettings settings;
    private final Environment environment;
    private final AiTextClient client = new AiTextClient();

    public GmsChatClient(AiSettings settings, Environment environment) {
        this.settings = settings;
        this.environment = environment;
    }

    public boolean isEnabled() {
        return "true".equalsIgnoreCase(environment.getProperty("NEWSTOON_CHAT_ENABLED", "").strip());
    }

    public String complete(List<Message> messages) {
        if (!isEnabled()) {
            throw new AiException(GMS_DISABLED, "AI 기사질문 기능이 비활성화되어 있습니다.");
        }
        var config = settings.text(CHAT);
        var request = client.prepare(CHAT, config);
        var response = request.call(messages, () -> { });
        var result = response == null ? null : response.getResult();
        var output = result == null ? null : result.getOutput();
        var text = output == null ? null : output.getText();
        if (text == null || text.isBlank()) {
            throw emptyResponse();
        }
        return text.strip();
    }

    public static AiException emptyResponse() {
        return new AiException(REQUEST_FAILED, "AI 모델 응답이 비어 있습니다.");
    }
}
