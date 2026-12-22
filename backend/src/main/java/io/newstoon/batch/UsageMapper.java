package io.newstoon.batch;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;

@Mapper
interface UsageMapper {
    record Attempt(OffsetDateTime startedAt, Long executionId, String requestId, Long articleId,
                   String source, String purpose, Integer cutNo, String model, String outcome,
                   Integer inputTokens, Integer outputTokens, Integer totalTokens, Integer images,
                   String currency, BigDecimal cost, boolean retry) { }

    // 재시도는 조회 기간 이전 실행의 동일 작업까지 대조한다. 외부 기사 키와 응답 전문은 읽지 않는다.
    @Select("""
            SELECT u.started_at, u.batch_execution_id AS execution_id, u.generation_request_id AS request_id, u.article_id,
                   u.source_provider AS source, u.purpose, u.cut_no, u.requested_model AS model, u.outcome,
                   u.input_tokens, u.output_tokens, u.total_tokens, u.image_count AS images, u.currency, u.estimated_cost AS cost,
                   EXISTS (SELECT 1 FROM ai_usage p WHERE p.provider = 'GMS' AND p.operation_id = u.operation_id
                       AND (p.started_at < u.started_at OR (p.started_at = u.started_at AND p.attempt_id < u.attempt_id))) AS retry
            FROM ai_usage u
            WHERE u.provider = 'GMS' AND u.started_at >= #{start} AND u.started_at < #{end}
              AND (CAST(#{execution} AS BIGINT) IS NULL OR u.batch_execution_id = #{execution})
            ORDER BY u.started_at DESC, u.attempt_id DESC
            """)
    List<Attempt> attempts(OffsetDateTime start, OffsetDateTime end, Long execution);

    // 전송 전 차단에는 ai_usage 행이 없다. Spring Batch의 종료 시각은 서버 현지 시각이다.
    @Select("""
            SELECT e.JOB_EXECUTION_ID FROM BATCH_JOB_EXECUTION e
            JOIN BATCH_JOB_INSTANCE i ON e.JOB_INSTANCE_ID = i.JOB_INSTANCE_ID
            JOIN BATCH_JOB_EXECUTION_PARAMS p ON p.JOB_EXECUTION_ID = e.JOB_EXECUTION_ID
            WHERE i.JOB_NAME = 'newsToonCreateJob' AND p.PARAMETER_NAME = 'mode' AND p.PARAMETER_VALUE = 'GMS'
              AND e.STATUS = 'FAILED' AND COALESCE(e.END_TIME, e.CREATE_TIME) >= #{start}
              AND COALESCE(e.END_TIME, e.CREATE_TIME) < #{end}
              AND (CAST(#{execution} AS BIGINT) IS NULL OR e.JOB_EXECUTION_ID = #{execution})
            ORDER BY e.JOB_EXECUTION_ID DESC
            """)
    List<Long> failures(LocalDateTime start, LocalDateTime end, Long execution);
}
