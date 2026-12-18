package io.newstoon.batch;

import io.newstoon.ai.AiUsage;
import io.newstoon.ai.GenerationPolicy;
import io.newstoon.ai.GmsRunGuard;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class BatchExecutionQuery {
    private final BatchExecutionMapper mapper;
    private final JobRepository jobs;
    private final GmsRunGuard guard;

    BatchExecutionQuery(BatchExecutionMapper mapper, JobRepository jobs, GmsRunGuard guard) {
        this.mapper = mapper;
        this.jobs = jobs;
        this.guard = guard;
    }

    record Page(List<BatchExecutionView> items, int page, int size, long totalElements, boolean hasNext) { }

    public Page page(int page, int size, String jobName, String status) {
        long offset = (long) page * size;
        long count = mapper.count(jobName, status);
        if (offset >= count) {
            return new Page(List.of(), page, size, count, false);
        }
        var items = mapper.ids(jobName, status, size, offset).stream().map(this::read).toList();
        return new Page(items, page, size, count, offset + items.size() < count);
    }

    public Optional<BatchExecutionView> detail(long id) {
        // JDBC JobRepository는 없는 ID를 조회하면 예외를 던진다. 목록에서는 중복 확인하지 않는다.
        return mapper.exists(id) ? Optional.of(read(id)) : Optional.empty();
    }

    private BatchExecutionView read(long id) {
        var job = jobs.getJobExecution(id);
        return BatchExecutionView.from(job, calls(job));
    }

    private List<GmsRunGuard.Step> calls(JobExecution job) {
        var params = job.getJobParameters();
        if (!NewsToonCreateJob.NAME.equals(job.getJobInstance().getJobName())
                || !GenerationPolicy.Mode.GMS.name().equals(params.getString("mode"))) {
            return List.of();
        }
        return guard.executionSteps(new AiUsage.Generation(params.getString("requestId"), job.getId()));
    }
}
