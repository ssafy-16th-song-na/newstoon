package io.newstoon.ai;

import io.newstoon.ai.AiSettings.Purpose;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.util.List;

@Mapper
public interface AiUsageMapper {
    @Insert("""
            INSERT INTO ai_usage (attempt_id, operation_id, generation_request_id, batch_execution_id,
                source_provider, source_article_key, source_revision, article_id,
                purpose, cut_no, provider, requested_model, image_size, image_quality,
                outcome, price_version, price_unit, currency, unit_price, output_price, cost_status)
            VALUES (#{a.attemptId}, #{operation}, #{a.generation.requestId}, #{a.generation.batchExecutionId},
                #{a.article.sourceProvider}, #{a.article.sourceArticleKey}, #{a.article.sourceRevision},
                #{a.article.articleId}, #{a.call.purpose}, #{a.call.cutNo}, 'GMS', #{a.call.requestedModel},
                #{a.call.imageSize}, #{a.call.imageQuality}, 'PENDING',
                #{price.priceVersion}, #{price.priceUnit}, #{price.currency},
                #{price.unitPrice}, #{price.outputPrice}, 'UNKNOWN')
            """)
    int insert(@Param("a") AiUsage.Attempt attempt, @Param("operation") String operationId,
               @Param("price") AiPricing.Rate price);

    @Select("""
            SELECT price_version, currency, price_unit, unit_price, output_price FROM ai_usage
            WHERE attempt_id = #{attemptId} AND outcome = 'PENDING' AND price_version IS NOT NULL
            """)
    AiPricing.Rate pendingRate(String attemptId);

    @Update("""
            UPDATE ai_usage SET outcome = #{outcome}, finished_at = CURRENT_TIMESTAMP,
                response_model = #{r.responseModel}, input_tokens = #{r.inputTokens},
                output_tokens = #{r.outputTokens}, total_tokens = #{r.totalTokens}, image_count = #{r.imageCount},
                estimated_cost = #{amount}, cost_status = #{status}
            WHERE attempt_id = #{a.attemptId} AND operation_id = #{operation}
                AND requested_model = #{a.call.requestedModel} AND outcome = 'PENDING'
            """)
    int finish(@Param("a") AiUsage.Attempt attempt, @Param("operation") String operationId,
               @Param("outcome") AiUsage.Outcome outcome, @Param("r") AiUsage.Reading reading,
               @Param("amount") BigDecimal amount, @Param("status") String status);

    // 게시 트랜잭션 안에서 호출한다. 롤백 시 연결만 취소되고 사용량은 그대로 남는다.
    @Update("""
            UPDATE ai_usage SET article_id = #{articleId}
            WHERE generation_request_id = #{requestId} AND article_id IS NULL
              AND EXISTS (SELECT 1 FROM article a WHERE a.article_id = #{articleId}
                    AND a.source_provider = ai_usage.source_provider
                    AND a.source_article_key = ai_usage.source_article_key
                    AND a.source_revision IS NOT DISTINCT FROM ai_usage.source_revision)
            """)
    int linkArticle(@Param("requestId") String requestId, @Param("articleId") long articleId);

    record Summary(String sourceRevision, Purpose purpose, String currency, long attempts,
                   long unknownCount, BigDecimal knownCost) { }

    @Select("""
            SELECT source_revision, purpose, currency, COUNT(*) AS attempts,
                   COUNT(*) - COUNT(estimated_cost) AS unknown_count, SUM(estimated_cost) AS known_cost
              FROM ai_usage
             WHERE source_provider = #{provider} AND source_article_key = #{key}
             GROUP BY source_revision, purpose, currency
             ORDER BY source_revision, purpose, currency
            """)
    List<Summary> summarize(@Param("provider") String provider, @Param("key") String key);

    record ExecutionSummary(Long batchExecutionId, String currency, long attempts,
                            long unknownCount, BigDecimal knownCost) { }

    @Select("""
            SELECT batch_execution_id, currency, COUNT(*) AS attempts,
                   COUNT(*) - COUNT(estimated_cost) AS unknown_count, SUM(estimated_cost) AS known_cost
              FROM ai_usage
             WHERE generation_request_id = #{requestId}
             GROUP BY batch_execution_id, currency
             ORDER BY batch_execution_id, currency
            """)
    List<ExecutionSummary> summarizeGeneration(String requestId);
}
