package io.newstoon.rag;

import io.newstoon.ai.AiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@RestController
final class ChatController {
    private static final Logger log = LoggerFactory.getLogger(ChatController.class);
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private final ChatService chat;
    private final ChatSuggestions suggestions;

    ChatController(ChatService chat, ChatSuggestions suggestions) {
        this.chat = chat;
        this.suggestions = suggestions;
    }

    record ErrorBody(String code, String message, String field) {}

    private static long parseId(String toonId) {
        if (!toonId.matches("[1-9][0-9]{0,18}")) return 0;
        try {
            return Long.parseLong(toonId);
        } catch (NumberFormatException invalid) {
            return 0;
        }
    }

    private static ResponseEntity<ErrorBody> invalidId() {
        return ResponseEntity.badRequest().body(
                new ErrorBody("INVALID_PARAMETER", "toonId는 양의 64비트 정수여야 합니다.", "toonId"));
    }

    private static ResponseEntity<ErrorBody> missing() {
        return ResponseEntity.status(404).body(
                new ErrorBody("TOON_NOT_FOUND", "공개된 뉴스툰을 찾을 수 없습니다.", null));
    }

    @GetMapping("/api/toons/{toonId}/chat/suggestions")
    ResponseEntity<?> suggestions(@PathVariable String toonId) {
        long id = parseId(toonId);
        if (id == 0) return invalidId();
        var result = suggestions.find(id);
        if (result.isEmpty()) return missing();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("X-NewsToon-Chat-Mode", chat.usesGms() ? "GMS" : "LOCAL")
                .body(result.get());
    }

    @PostMapping(value = "/api/toons/{toonId}/chat", consumes = "application/json")
    ResponseEntity<?> ask(@PathVariable String toonId, @RequestBody byte[] json) {
        long id = parseId(toonId);
        if (id == 0) return invalidId();

        // 기사, 대화 이력, 근거와 모델 설정은 요청 본문에서 받지 않는다.
        String question;
        try {
            var body = JSON.readTree(json);
            if (!body.isObject() || body.size() != 1 || !body.path("question").isString()) return invalidQuestion();
            question = body.path("question").asString();
        } catch (JacksonException invalid) {
            return invalidQuestion();
        }

        var result = chat.ask(id, question);
        if (result.isEmpty()) return missing();
        return ResponseEntity.ok(result.get());
    }

    @ExceptionHandler({ArticleRetrieval.InvalidQuestion.class, HttpMessageNotReadableException.class})
    ResponseEntity<ErrorBody> invalidQuestion() {
        return ResponseEntity.badRequest().body(
                new ErrorBody("INVALID_PARAMETER", "question에 공백이 아닌 1~300자의 질문을 입력하세요.", "question"));
    }

    @ExceptionHandler(AiException.class)
    ResponseEntity<ErrorBody> providerFailure() {
        return ResponseEntity.status(502).body(
                new ErrorBody("AI_UNAVAILABLE", "답변 서비스에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요.", null));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorBody> failed(Exception error) {
        log.error("기사 질문 처리 실패 type={}", error.getClass().getSimpleName());
        return ResponseEntity.internalServerError().body(
                new ErrorBody("INTERNAL_ERROR", "질문을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.", null));
    }
}
