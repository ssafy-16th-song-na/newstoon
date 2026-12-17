package io.newstoon.ai;

import io.newstoon.ai.AiSettings.Purpose;
import io.newstoon.ai.GenerationPolicy.Mode;
import io.newstoon.ai.GenerationPolicy.Source;
import org.springframework.ai.chat.metadata.EmptyUsage;
import org.springframework.ai.chat.model.ChatResponse;

import java.util.Objects;
import java.util.UUID;

/** 기사나 프롬프트 원문, 공급자 예외 및 인증 설정은 이 경계를 넘기지 않는다. */
public interface AiUsage {
    enum Outcome { PENDING, SUCCESS, INVALID_RESPONSE, REQUEST_FAILED }

    record ArticleRef(String sourceProvider, String sourceArticleKey, String sourceRevision, Long articleId) { }

    // 관리자가 재실행할 때는 원래 생성 요청 ID를 유지하고 배치 실행 ID만 교체한다.
    record Generation(String requestId, Long batchExecutionId) {
        public Generation {
            requestId = UUID.fromString(requestId).toString();
        }

        public static Generation create() {
            return new Generation(UUID.randomUUID().toString(), null);
        }
    }

    record Call(Purpose purpose, String requestedModel, Integer cutNo, String imageSize, String imageQuality) {
        public Call {
            Objects.requireNonNull(purpose);
            Objects.requireNonNull(requestedModel);
            if (purpose == Purpose.IMAGE) {
                if (cutNo == null || cutNo < 1 || cutNo > 4 || imageSize == null || imageQuality == null) {
                    throw new IllegalArgumentException("이미지 요청의 컷 번호와 규격을 확인하세요.");
                }
            } else if (cutNo != null || imageSize != null || imageQuality != null) {
                throw new IllegalArgumentException("이미지 요청에만 컷 번호와 규격을 지정하세요.");
            }
        }

        public static Call storyboard(String model) {
            return new Call(Purpose.STORYBOARD, model, null, null, null);
        }
    }

    record Attempt(String attemptId, Generation generation, ArticleRef article, Call call) {
        public Attempt {
            attemptId = UUID.fromString(attemptId).toString();
            Objects.requireNonNull(generation);
            Objects.requireNonNull(article);
            Objects.requireNonNull(call);
        }

        public static Attempt create(Generation generation, ArticleRef article, Call call) {
            return new Attempt(UUID.randomUUID().toString(), generation, article, call);
        }

        public String operationId() {
            return generation.requestId() + ":" + call.purpose() + (call.cutNo() == null ? "" : ":" + call.cutNo());
        }
    }

    record Reading(String responseModel, Integer inputTokens, Integer outputTokens, Integer totalTokens,
                   Integer imageCount) {
        public Reading {
            if (responseModel != null && !responseModel.matches("[a-zA-Z0-9._:/-]{1,128}")) {
                responseModel = null;
            }
            inputTokens = nonNegative(inputTokens);
            outputTokens = nonNegative(outputTokens);
            totalTokens = nonNegative(totalTokens);
            imageCount = nonNegative(imageCount);
        }

        private static Integer nonNegative(Integer value) {
            return value == null || value < 0 ? null : value;
        }

        public static Reading unknown() {
            return new Reading(null, null, null, null, null);
        }

        static Reading from(ChatResponse response) {
            if (response == null || response.getMetadata() == null) {
                return unknown();
            }
            var metadata = response.getMetadata();
            var usage = metadata.getUsage();
            if (usage == null || usage instanceof EmptyUsage) {
                return new Reading(metadata.getModel(), null, null, null, null);
            }
            return new Reading(metadata.getModel(), usage.getPromptTokens(), usage.getCompletionTokens(),
                    usage.getTotalTokens(), null);
        }
    }

    /** 실제 전송 직전에 실행한다. 실행 한도·순서 위반, 중복 이벤트, 비과금 경로는 false를 반환한다. */
    boolean begin(Attempt attempt, Mode mode, Source source, boolean cacheHit);

    void finish(Attempt attempt, Outcome outcome, Reading reading);
}
