package io.newstoon.storyboard;

import io.newstoon.ai.AiException;
import io.newstoon.ai.GenerationPolicy.Mode;
import io.newstoon.ai.GenerationPolicy.Run;
import io.newstoon.collection.ArticleDecision;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;

import java.util.List;

import static io.newstoon.storyboard.StoryboardException.Reason.*;

@Service
public class StoryboardGenerator {
    private final StoryboardContract contract = new StoryboardContract();

    public StoryboardDocument generate(ArticleDecision decision, String styleKey, List<String> characterIds) {
        return generate(Run.mock(), decision, styleKey, characterIds);
    }

    public StoryboardDocument generate(Run run, ArticleDecision decision, String styleKey, List<String> characterIds) {
        var request = contract.presets().request(decision, styleKey, characterIds);
        String input = contract.requestJson(request);
        if (run.mode() == Mode.MOCK) {
            return contract.parse(request, MockStoryboard.response(request));
        }
        String response;
        try {
            response = run.requestStoryboard(List.of(new SystemMessage(contract.systemPrompt()),
                    new UserMessage(input)));
        } catch (AiException e) {
            var reason = switch (e.reason()) {
                case MODEL_NOT_CONFIGURED -> MODEL_NOT_CONFIGURED;
                case INVALID_CONFIGURATION -> INVALID_CONFIGURATION;
                case UNSUPPORTED_OPTION -> UNSUPPORTED_OPTION;
                case INPUT_LIMIT_EXCEEDED -> INPUT_LIMIT_EXCEEDED;
                case REQUEST_FAILED -> REQUEST_FAILED;
                default -> throw e;
            };
            throw new StoryboardException(reason, e.getMessage());
        }
        return contract.parse(request, response);
    }
}
