package io.newstoon.ai;

import io.newstoon.ai.AiSettings.Purpose;
import io.newstoon.ai.AiUsage.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Objects;

import static io.newstoon.ai.AiSettings.Purpose.*;
import static io.newstoon.ai.GmsRunGuard.Decision.*;

/** 관리자 시연 전용. 조회 결과만으로는 전송할 수 없고 AiUsage.begin의 커밋이 필요하다. */
@Mapper
public interface GmsRunGuard {
    enum Decision {
        ALLOWED, EXECUTION_CONFLICT, ARTICLE_MISMATCH, REVIEW_REQUIRED, INVALID_RESPONSE,
        ALREADY_SENT, OUT_OF_ORDER
    }

    record Step(String generationRequestId, Long batchExecutionId, String sourceProvider, String sourceArticleKey,
                String sourceRevision, Purpose purpose, Integer cutNo, Outcome outcome, boolean confirmedNotSent) {
        public boolean needsReview() {
            return !confirmedNotSent && (outcome == Outcome.PENDING || outcome == Outcome.REQUEST_FAILED);
        }
    }

    // 첫 요청은 ai_usage에 잠글 행이 없다. 짧은 조회·삽입 구간만 직렬화하고 HTTP 전에 해제한다.
    @Select("SELECT id FROM gms_dispatch_lock WHERE id = 1 FOR UPDATE")
    int lockForDispatch();

    @Select("""
            SELECT generation_request_id, batch_execution_id, source_provider, source_article_key,
                   source_revision, purpose, cut_no, outcome, not_sent_confirmed_at IS NOT NULL AS confirmed_not_sent
            FROM ai_usage
            WHERE provider = 'GMS' AND purpose IN ('STORYBOARD', 'IMAGE')
              AND (generation_request_id = #{requestId} OR batch_execution_id = #{batchExecutionId})
            ORDER BY COALESCE(cut_no, 0)
            """)
    List<Step> steps(Generation generation);

    @Update("""
            UPDATE ai_usage SET not_sent_confirmed_at = CURRENT_TIMESTAMP, not_sent_confirmed_by = #{admin}
            WHERE provider = 'GMS' AND purpose IN ('STORYBOARD', 'IMAGE')
              AND generation_request_id = #{requestId} AND batch_execution_id = #{executionId}
              AND outcome IN ('PENDING', 'REQUEST_FAILED') AND not_sent_confirmed_at IS NULL
            """)
    int confirmNotSent(String requestId, long executionId, String admin);

    // 실패한 배치를 새 UUID로 시작해 같은 기사·차수를 다시 전송하는 경로도 막는다.
    @Select("""
            SELECT MAX(batch_execution_id) FROM ai_usage
            WHERE provider = 'GMS' AND purpose IN ('STORYBOARD', 'IMAGE')
              AND source_provider = #{provider} AND source_article_key = #{articleKey}
              AND source_revision IS NOT DISTINCT FROM #{revision} AND generation_request_id <> #{requestId}
            """)
    Long otherExecution(String provider, String articleKey, String revision, String requestId);

    // 무효 응답(INVALID_RESPONSE)으로 재실행이 불가능한 이전 실행인지 확인한다.
    @Select("""
            SELECT COUNT(*) > 0 FROM ai_usage
            WHERE provider = 'GMS' AND purpose IN ('STORYBOARD', 'IMAGE')
              AND batch_execution_id = #{executionId} AND outcome = 'INVALID_RESPONSE'
            """)
    boolean hasInvalidResponse(long executionId);

    // 재실행이 같은 요청 ID를 사용하더라도 현재 실행의 전송만 집계한다.
    default List<Step> executionSteps(Generation generation) {
        return steps(generation).stream()
                .filter(step -> generation.requestId().equals(step.generationRequestId())
                        && Objects.equals(generation.batchExecutionId(), step.batchExecutionId()))
                .toList();
    }

    default Decision check(Generation generation, ArticleRef article, Call call) {
        if (call.purpose() != STORYBOARD && call.purpose() != IMAGE) {
            return OUT_OF_ORDER;
        }
        var history = steps(generation);
        int next = 0; // 대본 0, 본편 1~4
        for (var step : history) {
            if (!generation.requestId().equals(step.generationRequestId())) {
                return EXECUTION_CONFLICT;
            }
            if (!step.sourceProvider().equals(article.sourceProvider())
                    || !step.sourceArticleKey().equals(article.sourceArticleKey())
                    || !Objects.equals(step.sourceRevision(), article.sourceRevision())) {
                return ARTICLE_MISMATCH;
            }
            if (step.confirmedNotSent() && (step.outcome() == Outcome.PENDING || step.outcome() == Outcome.REQUEST_FAILED)) {
                continue;
            }
            if (step.needsReview()) {
                return REVIEW_REQUIRED;
            }
            if (step.outcome() == Outcome.INVALID_RESPONSE) {
                return INVALID_RESPONSE;
            }
            if (step.purpose() != (next == 0 ? STORYBOARD : IMAGE)
                    || !Objects.equals(step.cutNo(), next == 0 ? null : next)) {
                return OUT_OF_ORDER;
            }
            next++;
        }
        int requested = call.purpose() == STORYBOARD ? 0 : call.cutNo();
        if (requested < next) {
            return ALREADY_SENT;
        }
        return requested == next ? ALLOWED : OUT_OF_ORDER;
    }
}
