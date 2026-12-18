package io.newstoon.ai;

import io.newstoon.rag.ChatService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** 오류 응답을 검증하는 테스트 서버에서만 명시적으로 등록한다. */
public class UnavailableChat {
    @Bean
    @Primary
    ChatService.Answerer unavailableAnswerer() {
        return (question, evidence) -> {
            throw new AiException(AiException.Reason.REQUEST_FAILED, "test-provider-internal-detail");
        };
    }
}
