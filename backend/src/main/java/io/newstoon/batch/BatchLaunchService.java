package io.newstoon.batch;

import io.newstoon.ai.AiUsage.Generation;
import io.newstoon.ai.AiUsage.Outcome;
import io.newstoon.ai.GenerationPolicy.Mode;
import io.newstoon.ai.GmsRunGuard;
import io.newstoon.batch.NewsToonCreateJob.Provider;
import jakarta.annotation.PreDestroy;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.configuration.support.MapJobRegistry;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.JobExecutionException;
import org.springframework.batch.core.launch.support.TaskExecutorJobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.concurrent.DelegatingSecurityContextRunnable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static io.newstoon.batch.NewsToonCreateJob.NAME;

@Service
final class BatchLaunchService implements SmartInitializingSingleton {
    private static final List<String> JOBS = List.of(NAME, DailyViewStatisticsJob.NAME);
    private final NewsToonCreateJob job;
    private final DailyViewStatisticsJob statistics;
    private final JobRepository jobs;
    private final BatchExecutionMapper mapper;
    private final GmsRunGuard guard;
    private final TaskExecutorJobOperator operator = new TaskExecutorJobOperator();
    @Value("${newstoon.batch.recover-on-startup:true}")
    private boolean recoverOnStartup = true;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("toon-batch").factory());

    BatchLaunchService(NewsToonCreateJob job, JobRepository jobs, BatchExecutionMapper mapper,
                       GmsRunGuard guard, DailyViewStatisticsJob statistics) throws Exception {
        this.job = job;
        this.statistics = statistics;
        this.jobs = jobs;
        this.mapper = mapper;
        this.guard = guard;
        operator.setJobRepository(jobs);
        operator.setJobRegistry(new MapJobRegistry());
        operator.setTaskExecutor(task -> worker.execute(new DelegatingSecurityContextRunnable(task)));
        operator.afterPropertiesSet();
    }

    @Override
    public void afterSingletonsInstantiated() {
        // 공유 DB의 다른 서버가 실행 중인 작업은 복구 대상으로 취급하지 않는다.
        if (!recoverOnStartup) return;
        for (String name : JOBS) {
            Long interrupted = mapper.running(name);
            if (interrupted != null) operator.recover(jobs.getJobExecution(interrupted));
        }
    }

    @PreDestroy
    void close() {
        worker.close();
    }

    record Receipt(String executionId, String rootExecutionId, String previousExecutionId) {
        static Receipt of(JobExecution job) {
            var params = job.getJobParameters();
            Long previous = params.getLong("previousExecutionId");
            return new Receipt(Long.toString(job.getId()), params.getLong("rootExecutionId", job.getId()).toString(),
                    previous == null ? null : previous.toString());
        }
    }

    static final class Rejected extends RuntimeException {
        final Long executionId;

        Rejected(String code, Long executionId) {
            super(code);
            this.executionId = executionId;
        }
    }

    // 로컬 서버 한 대에서 조회부터 STARTING 기록까지 직렬화한다. 수집과 생성은 잠금 밖에서 실행한다.
    synchronized Receipt start(Provider provider, Mode mode, LocalDate date, String key) throws JobExecutionException {
        if (key != null) {
            Long existing = mapper.find(NAME, "clientRequestId", key);
            if (existing != null) {
                var saved = jobs.getJobExecution(existing);
                var params = saved.getJobParameters();
                if (!provider.name().equals(params.getString("provider")) || !mode.name().equals(params.getString("mode"))) {
                    throw new Rejected("KEY_CONFLICT", existing);
                }
                return Receipt.of(saved);
            }
        }
        checkIdle();
        return Receipt.of(job.launch(operator, provider, date, mode, key, null));
    }

    synchronized Receipt aggregate(LocalDate date, String key) throws JobExecutionException {
        if (key != null) {
            Long existing = mapper.find(DailyViewStatisticsJob.NAME, "clientRequestId", key);
            if (existing != null) {
                var saved = jobs.getJobExecution(existing);
                if (!date.equals(saved.getJobParameters().getLocalDate("date"))) {
                    throw new Rejected("KEY_CONFLICT", existing);
                }
                return Receipt.of(saved);
            }
        }
        checkIdle();
        return Receipt.of(statistics.launch(operator, date, key));
    }

    synchronized Receipt retry(long id, Mode mode, boolean confirmNotSent) throws JobExecutionException {
        if (!mapper.exists(id)) throw new Rejected("EXECUTION_NOT_FOUND", null);
        var previous = jobs.getJobExecution(id);
        if (!NAME.equals(previous.getJobInstance().getJobName()) || previous.getStatus() != BatchStatus.FAILED) {
            throw new Rejected("NOT_RETRYABLE", id);
        }
        var params = previous.getJobParameters();
        if (!mode.name().equals(params.getString("mode"))) throw new Rejected("MODE_MISMATCH", id);
        Long child = mapper.find(NAME, "previousExecutionId", Long.toString(id));
        if (child != null) throw new Rejected("ALREADY_RETRIED", child);
        checkIdle();
        var generation = new Generation(params.getString("requestId"), id);
        var history = guard.steps(generation);
        if (history.stream().anyMatch(step -> step.outcome() == Outcome.INVALID_RESPONSE)) {
            throw new Rejected("NOT_RETRYABLE", id);
        }
        boolean review = history.stream().anyMatch(GmsRunGuard.Step::needsReview);
        if (review && !confirmNotSent) throw new Rejected("REVIEW_REQUIRED", id);
        if (confirmNotSent) {
            if (!review || mode != Mode.GMS || history.stream().filter(GmsRunGuard.Step::needsReview).count() != 1
                    || guard.confirmNotSent(generation.requestId(), id,
                        SecurityContextHolder.getContext().getAuthentication().getName()) != 1) {
                throw new Rejected("CONFIRMATION_MISMATCH", id);
            }
        }
        return Receipt.of(job.launch(operator, Provider.valueOf(params.getString("provider")),
                params.getLocalDate("date"), mode, null, previous));
    }

    private void checkIdle() {
        for (String name : JOBS) {
            Long active = mapper.running(name);
            if (active != null) throw new Rejected("ALREADY_RUNNING", active);
        }
    }
}
