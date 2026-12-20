package io.newstoon.batch;

import io.newstoon.ai.AiException;
import io.newstoon.ai.AiSettings.Purpose;
import io.newstoon.ai.AiUsage.Outcome;
import io.newstoon.ai.GenerationPolicy.Mode;
import io.newstoon.ai.GmsRunGuard;
import io.newstoon.collection.ArticleDecision.SkipReason;
import io.newstoon.collection.globalvoices.GlobalVoicesException;
import io.newstoon.collection.policy.PolicyBriefingException;
import io.newstoon.image.PanelException;
import io.newstoon.storyboard.StoryboardException;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.batch.infrastructure.item.ExecutionContext;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** 실행 컨텍스트, 파라미터, 종료 메시지, 예외와 사용량 원본은 응답에 포함하지 않는다. */
record BatchExecutionView(String executionId, String rootExecutionId, String previousExecutionId,
                          String jobName, BatchStatus status, String result,
                          LocalDateTime createdAt, LocalDateTime startedAt, LocalDateTime endedAt,
                          List<Step> steps, Failure failure, Generation generation, Statistics statistics) {

    record Statistics(LocalDate date, Long starts, Long finishes) {
        static Statistics from(JobExecution job) {
            if (!DailyViewStatisticsJob.NAME.equals(job.getJobInstance().getJobName())) return null;
            var date = job.getJobParameters().getLocalDate("date");
            if (job.getStatus() != BatchStatus.COMPLETED) return new Statistics(date, null, null);
            var result = job.getExecutionContext();
            return new Statistics(date, result.getLong("starts"), result.getLong("finishes"));
        }
    }

    record Step(String name, BatchStatus status, LocalDateTime startedAt, LocalDateTime endedAt,
                long readCount, long writeCount, long filterCount, long skipCount, long rollbackCount) {
        static Step from(StepExecution step) {
            return new Step(step.getStepName(), step.getStatus(), step.getStartTime(), step.getEndTime(),
                    step.getReadCount(), step.getWriteCount(), step.getFilterCount(),
                    step.getSkipCount(), step.getRollbackCount());
        }
    }

    record Failure(String step, String reason, Integer cut, String message) { }
    record Call(Purpose purpose, Integer cutNo, Outcome outcome) { }
    record Generation(Mode mode, NewsToonCreateJob.Provider provider, Integer collected,
                      String selection, Map<String, Integer> skipped, BatchStatus storyboardStatus,
                      int completedCuts, String validationStatus, boolean published, String toonId,
                      int attempts, List<Call> calls, int reusedCuts, boolean reviewRequired, String retryExecutionId) { }

    static BatchExecutionView from(JobExecution job, List<GmsRunGuard.Step> usage) {
        var name = job.getJobInstance().getJobName();
        boolean creation = NewsToonCreateJob.NAME.equals(name);
        var steps = job.getStepExecutions().stream().sorted(Comparator.comparingLong(StepExecution::getId))
                .map(Step::from).toList();
        var context = job.getExecutionContext();
        String result = outcome(job.getStatus(), creation ? context.get("result") : null);
        var failure = job.getStatus() == BatchStatus.FAILED ? failure(steps, creation ? context : null) : null;
        var generation = creation ? generation(job, steps, usage, result, failure) : null;
        var receipt = creation ? BatchLaunchService.Receipt.of(job) : null;
        return new BatchExecutionView(Long.toString(job.getId()), creation ? receipt.rootExecutionId() : null,
                creation ? receipt.previousExecutionId() : null, name, job.getStatus(), result,
                job.getCreateTime(), job.getStartTime(), job.getEndTime(), steps, failure, generation, Statistics.from(job));
    }

    private static String outcome(BatchStatus status, Object value) {
        if (status == BatchStatus.FAILED && "BLOCKED".equals(value)) return "BLOCKED";
        if (status == BatchStatus.COMPLETED && value instanceof String code
                && Set.of("MOCK_COMPLETED", "PUBLISHED", "NO_CANDIDATE").contains(code)) {
            return code;
        }
        return status.name();
    }

    private static Generation generation(JobExecution job, List<Step> steps, List<GmsRunGuard.Step> usage,
                                         String result, Failure failure) {
        var context = job.getExecutionContext();
        var params = job.getJobParameters();
        var mode = Mode.valueOf(params.getString("mode"));
        var provider = NewsToonCreateJob.Provider.valueOf(params.getString("provider"));
        var calls = usage.stream().map(s -> new Call(s.purpose(), s.cutNo(), s.outcome())).toList();
        // 세 번째 컷 전송 중에도 이미 검증을 마친 앞 두 장만 센다. 실패·대기는 완료로 보지 않는다.
        int reused = context.getInt("reusedCuts", 0);
        int cuts = mode == Mode.GMS ? reused + (int) calls.stream()
                .filter(c -> c.purpose() == Purpose.IMAGE && c.outcome() == Outcome.SUCCESS).count()
                : context.getInt("completedCuts", 0);
        var selection = switch (context.getString("selection", "")) {
            case "NEW" -> "NEW";
            case "CORRECTION" -> "CORRECTION";
            default -> null;
        };
        boolean published = mode == Mode.GMS && "PUBLISHED".equals(result);
        String toonId = published && context.get("toonId") instanceof Long id ? id.toString() : null;
        return new Generation(mode, provider, (Integer) context.get("collected"), selection, skips(context),
                stepStatus(steps, "storyboard"), Math.clamp(cuts, 0, 4),
                validation(steps, failure), published, toonId, calls.size(), calls, reused,
                job.getStatus() == BatchStatus.FAILED && usage.stream().anyMatch(GmsRunGuard.Step::needsReview),
                context.get("retryExecutionId") instanceof Long id ? id.toString() : null);
    }

    private static Map<String, Integer> skips(ExecutionContext context) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        if (context.getInt("skip.EMPTY_SOURCE", 0) > 0) counts.put("EMPTY_SOURCE", 1);
        for (var reason : SkipReason.values()) {
            int count = context.getInt("skip." + reason.name(), 0);
            if (count > 0) counts.put(reason.name(), count);
        }
        return counts;
    }

    private static BatchStatus stepStatus(List<Step> steps, String name) {
        return steps.stream().filter(s -> s.name().equals(name)).map(Step::status).findFirst().orElse(null);
    }

    private static String validation(List<Step> steps, Failure failure) {
        var images = stepStatus(steps, "images");
        if (images == null) return "NOT_STARTED";
        if (failure != null && "INVALID_IMAGE".equals(failure.reason())) return "FAILED";
        if (images == BatchStatus.COMPLETED) return "PASSED";
        if (images == BatchStatus.STARTED) return "IN_PROGRESS";
        return "INCOMPLETE";
    }

    private static Failure failure(List<Step> steps, ExecutionContext context) {
        String step = steps.stream().filter(s -> s.status() == BatchStatus.FAILED)
                .map(Step::name).findFirst().orElse(null);
        Integer cut = context != null && context.get("failedCut") instanceof Integer n && n >= 1 && n <= 4 ? n : null;
        String reason = context == null ? "PROCESSING_FAILED" : safeReason(context.get("reason"));
        String message = switch (reason) {
            case "GMS_DISABLED", "ADMIN_REQUIRED" -> "GMS 실행 권한과 서버 허용 설정을 확인해 주세요.";
            case "LIMIT_EXCEEDED", "INPUT_LIMIT_EXCEEDED", "INVALID_RUN_LIMIT" -> "생성 한도와 입력량을 확인해 주세요.";
            case "INVALID_IMAGE", "INVALID_RESPONSE" -> "응답 검증에 실패했습니다.";
            case "REQUEST_FAILED", "HTTP_ERROR", "API_ERROR" -> "외부 요청 처리에 실패했습니다.";
            case "RETRY_REQUIRED" -> "같은 기사의 기존 실행을 확인해 주세요.";
            case "CHECKPOINT_MISSING", "ARTICLE_CHANGED" -> "이전 생성 자료 또는 동일한 기사를 확인할 수 없습니다.";
            case "STORAGE_FAILED" -> "이미지 저장에 실패했습니다.";
            default -> "작업을 완료하지 못했습니다. 실패 단계와 사유 코드를 확인해 주세요.";
        };
        return new Failure(step, reason, cut, message);
    }

    private static String safeReason(Object value) {
        if (value instanceof String code && Set.of("SAMPLE_READ_FAILED", "RETRY_REQUIRED",
                "CHECKPOINT_MISSING", "ARTICLE_CHANGED").contains(code)) return code;
        for (var type : List.of(AiException.Reason.class, StoryboardException.Reason.class,
                PanelException.Reason.class, GlobalVoicesException.Reason.class, PolicyBriefingException.Reason.class)) {
            for (var reason : type.getEnumConstants()) {
                if (reason.name().equals(value)) return reason.name();
            }
        }
        return "PROCESSING_FAILED";
    }
}
