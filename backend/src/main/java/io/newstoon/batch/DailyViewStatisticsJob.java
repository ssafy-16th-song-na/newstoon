package io.newstoon.batch;

import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.JobExecutionException;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

@Service
final class DailyViewStatisticsJob {
    static final String NAME = "dailyViewStatisticsJob";
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final JobRepository repository;
    private final PlatformTransactionManager transactions;
    private final DailyViewStatisticsMapper mapper;

    DailyViewStatisticsJob(JobRepository repository, PlatformTransactionManager transactions,
                           DailyViewStatisticsMapper mapper) {
        this.repository = repository;
        this.transactions = transactions;
        this.mapper = mapper;
    }

    JobExecution launch(JobOperator operator, LocalDate date, String key) throws JobExecutionException {
        var from = date.atStartOfDay(SEOUL).toOffsetDateTime();
        var until = date.plusDays(1).atStartOfDay(SEOUL).toOffsetDateTime();
        var parameters = new JobParametersBuilder().addLocalDate("date", date)
                .addString("requestId", UUID.randomUUID().toString());
        if (key != null) parameters.addString("clientRequestId", key);

        var step = new StepBuilder("aggregateViews", repository).tasklet((contribution, context) -> {
            // 삭제와 재삽입이 함께 커밋된다. 입력이 사라진 날짜도 이전 값이 남지 않는다.
            mapper.includeStarts(date, from, until);
            mapper.clear(date);
            int rows = mapper.aggregate(date);
            mapper.markRefreshed(date);
            contribution.incrementWriteCount(rows);
            var totals = mapper.totals(date);
            var result = contribution.getStepExecution().getJobExecution().getExecutionContext();
            result.putLong("starts", totals.starts());
            result.putLong("finishes", totals.finishes());
            return RepeatStatus.FINISHED;
        }, transactions).build();
        var job = new JobBuilder(NAME, repository).preventRestart().start(step).build();
        return operator.start(job, parameters.toJobParameters());
    }
}
