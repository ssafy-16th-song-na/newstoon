package io.newstoon.storyboard;

import io.newstoon.ai.AiException;
import io.newstoon.ai.AiSettings;
import io.newstoon.ai.AiTextClient;
import io.newstoon.collection.ArticleDecision;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;

import java.util.List;

import static io.newstoon.storyboard.StoryboardException.Reason.*;

@Service
public class StoryboardGenerator {
    private final StoryboardContract contract = new StoryboardContract();
    private final AiTextClient client;

    StoryboardGenerator(AiTextClient client) {
        this.client = client;
    }

    public StoryboardDocument generate(ArticleDecision decision, String styleKey, List<String> characterIds) {
        var request = contract.presets().request(decision, styleKey, characterIds);
        String input = contract.requestJson(request);
        String response;
        try {
            response = client.call(AiSettings.Purpose.STORYBOARD,
                    List.of(new SystemMessage(contract.systemPrompt()), new UserMessage(input)));
        } catch (AiException e) {
            var reason = switch (e.reason()) {
                case MODEL_NOT_CONFIGURED -> MODEL_NOT_CONFIGURED;
                case INVALID_CONFIGURATION -> INVALID_CONFIGURATION;
                case UNSUPPORTED_OPTION -> UNSUPPORTED_OPTION;
                case INPUT_LIMIT_EXCEEDED -> INPUT_LIMIT_EXCEEDED;
                case REQUEST_FAILED -> REQUEST_FAILED;
            };
            throw new StoryboardException(reason, e.getMessage());
        }
        return contract.parse(request, response);
    }
}
