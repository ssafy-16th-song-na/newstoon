package io.newstoon.ai;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingRegistry;
import com.knuddels.jtokkit.api.EncodingType;
import com.knuddels.jtokkit.api.ModelType;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;

import java.util.List;
import java.util.Locale;

import static io.newstoon.ai.AiException.Reason.*;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class TokenBudget {
    private static final EncodingRegistry ENCODINGS = Encodings.newLazyEncodingRegistry();
    private final Encoding encoding;
    private final int limit;

    static TokenBudget forModel(String model, String name, int maxInput, int context, int output) {
        var known = ModelType.fromName(model);
        int window = Math.min(context, known.map(ModelType::getMaxContextLength).orElse(Integer.MAX_VALUE));
        if (window <= output) {
            throw new AiException(INVALID_CONFIGURATION, "모델 문맥 한도에 입력을 넣을 공간이 없습니다.");
        }
        EncodingType type = switch (name.toUpperCase(Locale.ROOT)) {
            case "AUTO" -> known.map(ModelType::getEncodingType).orElse(null);
            case "CL100K_BASE" -> EncodingType.CL100K_BASE;
            case "O200K_BASE" -> EncodingType.O200K_BASE;
            default -> throw new AiException(UNSUPPORTED_OPTION, "지원하지 않는 토큰 인코딩입니다.");
        };
        return new TokenBudget(type == null ? null : ENCODINGS.getEncoding(type), Math.min(maxInput, window - output));
    }

    private TokenBudget(Encoding encoding, int limit) {
        this.encoding = encoding;
        this.limit = limit;
    }

    void checkText(String text) {
        check(count(text));
    }

    void checkMessages(List<Message> messages) {
        if (messages.isEmpty()) {
            throw new AiException(UNSUPPORTED_OPTION, "대화에 메시지가 필요합니다.");
        }
        // OpenAI Cookbook의 텍스트 대화 추정식. 응답 시작과 각 메시지의 역할·본문·구분자를 포함한다.
        long total = 3;
        for (Message message : messages) {
            boolean textOnly = message instanceof SystemMessage
                    || (message instanceof UserMessage user && user.getMedia().isEmpty())
                    || (message instanceof AssistantMessage reply && reply.getMedia().isEmpty()
                        && reply.getToolCalls().isEmpty());
            if (!textOnly || message.getText() == null) {
                throw new AiException(UNSUPPORTED_OPTION, "텍스트 대화만 토큰 계산을 지원합니다.");
            }
            total += 3L + count(message.getMessageType().getValue()) + count(message.getText());
            check(total);
        }
    }

    private int count(String text) {
        // 알려지지 않은 호환 모델은 UTF-8 바이트 단위로 보수적으로 잡는다.
        return encoding == null ? text.getBytes(UTF_8).length : encoding.countTokensOrdinary(text);
    }

    private void check(long tokens) {
        if (tokens > limit) {
            throw new AiException(INPUT_LIMIT_EXCEEDED, "입력 토큰 한도를 초과했습니다.");
        }
    }
}
