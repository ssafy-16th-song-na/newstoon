package io.newstoon.batch;

import io.newstoon.ai.AiException;
import io.newstoon.ai.AiSettings.Purpose;
import io.newstoon.ai.AiUsage.Generation;
import io.newstoon.ai.AiUsage.Outcome;
import io.newstoon.ai.GenerationPolicy;
import io.newstoon.ai.GenerationPolicy.Mode;
import io.newstoon.ai.GmsRunGuard;
import io.newstoon.collection.ArticleDecision;
import io.newstoon.collection.globalvoices.GlobalVoicesException;
import io.newstoon.collection.policy.PolicyBriefingException;
import io.newstoon.image.PanelException;
import io.newstoon.image.PanelImages;
import io.newstoon.image.PanelStore;
import io.newstoon.persistence.NewsToonPublisher;
import io.newstoon.storyboard.ComicDuo;
import io.newstoon.storyboard.StoryboardDocument;
import io.newstoon.storyboard.StoryboardException;
import io.newstoon.storyboard.StoryboardGenerator;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.listener.JobExecutionListener;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.JobExecutionException;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.StepContribution;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/** 한 번의 명시적 실행에 공급원 하나와 생성 요청 UUID 하나를 부여한다. */
@Service
public class NewsToonCreateJob {
    public static final String NAME = "newsToonCreateJob";
    public enum Provider { POLICY_BRIEFING, GLOBAL_VOICES }

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final GenerationCheckpoint checkpoints;
    private final JobOperator operator;
    private final JobRepository repository;
    private final GenerationPolicy policy;
    private final GmsRunGuard guard;
    private final BatchArticles articles;
    private final StoryboardGenerator scripts;
    private final PanelImages panels;
    private final NewsToonPublisher publisher;
    private final String size;
    private final String quality;
    private final ComicDuo artwork;

    NewsToonCreateJob(JobOperator operator, JobRepository repository, GenerationPolicy policy, GmsRunGuard guard,
                      BatchArticles articles, StoryboardGenerator scripts, PanelImages panels,
                      NewsToonPublisher publisher, GenerationCheckpoint checkpoints,
                      @Value("${NEWSTOON_BATCH_IMAGE_SIZE:1024x1536}") String size,
                      @Value("${NEWSTOON_BATCH_IMAGE_QUALITY:low}") String quality,
                      @Value("${NEWSTOON_BATCH_ARTWORK:TORI_CLAY}") ComicDuo artwork) {
        this.checkpoints = checkpoints;
        this.operator = operator;
        this.repository = repository;
        this.policy = policy;
        this.guard = guard;
        this.articles = articles;
        this.scripts = scripts;
        this.panels = panels;
        this.publisher = publisher;
        this.size = size;
        this.quality = quality;
        this.artwork = artwork;
    }

    // 시연 화면에는 실행 가능 여부만 반환한다. 실행 시 권한과 설정을 다시 검사한다.
    boolean gmsEnabled() {
        try {
            policy.start(Mode.GMS).checkImageOptions(size, quality);
            return true;
        } catch (AiException unavailable) {
            return false;
        }
    }

    public JobExecution run(Provider provider, LocalDate date, Mode mode) throws JobExecutionException {
        return launch(operator, provider, date, mode, null, null);
    }

    JobExecution launch(JobOperator launcher, Provider provider, LocalDate date, Mode mode,
                        String key, JobExecution previous) throws JobExecutionException {
        String requestId = previous == null ? Generation.create().requestId()
                : previous.getJobParameters().getString("requestId");
        var parameters = new JobParametersBuilder()
                .addString("requestId", requestId)
                .addString("provider", Objects.requireNonNull(provider).name())
                .addLocalDate("date", Objects.requireNonNull(date))
                .addString("mode", (mode == null ? Mode.MOCK : mode).name());
        if (key != null) parameters.addString("clientRequestId", key);
        // 재개할 때는 저장된 컷과 같은 화풍을 사용한다. 이전 버전의 실행에는 이 키가 없다.
        String style = previous == null ? artwork.name() : previous.getJobParameters().getString("artwork");
        if (style != null) parameters.addString("artwork", style);
        if (previous != null) {
            parameters.addLong("previousExecutionId", previous.getId())
                    .addLong("rootExecutionId", previous.getJobParameters().getLong("rootExecutionId", previous.getId()));
        }

        // 실행별 객체에만 인증 설정·기사·대본을 둔다. JobParameters나 DB의 실행 컨텍스트에 직렬화하지 않는다.
        var work = new Work(previous == null ? null : previous.getExecutionContext());
        var collect = step("collect", work::collect);
        var job = new JobBuilder(NAME, repository).preventRestart()
                .listener(new JobExecutionListener() {
                    @Override public void afterJob(JobExecution execution) {
                        if (execution.getStatus() == BatchStatus.COMPLETED) checkpoints.clear(requestId);
                    }
                })
                .start(collect).on("NO_CANDIDATE").end("NO_CANDIDATE")
                .from(collect).on("COMPLETED").to(step("storyboard", work::storyboard))
                .next(step("images", work::images))
                .next(step("publish", work::publish))
                .from(collect).on("*").fail()
                .end().build();
        return launcher.start(job, parameters.toJobParameters());
    }

    private final class Work {
        private final ExecutionContext previous;
        private byte[] reference;

        Work(ExecutionContext previous) {
            this.previous = previous;
        }

        private void prepareDoodle(ExecutionContext result) {
            String expected = previous == null ? null : previous.getString("referenceSha256", null);
            if (previous != null && expected == null) return;
            if (expected != null) result.putString("referenceSha256", expected);
            reference = panels.loadDoodleReference();
            if (reference == null && expected == null) return;
            try {
                String actual = reference == null ? null :
                        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(reference));
                if (expected != null && !expected.equals(actual)) {
                    throw new PanelException(PanelException.Reason.UNSUPPORTED_REFERENCE, 0);
                }
                result.putString("referenceSha256", actual);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }

        private GenerationPolicy.Run run;
        private Provider provider;
        private String requestId;
        private GenerationCheckpoint.Saved saved;
        private ArticleDecision selected;
        private StoryboardDocument document;
        private PanelStore.Stored stored;

        void collect(StepContribution contribution, ExecutionContext result) throws IOException {
            var execution = contribution.getStepExecution().getJobExecution();
            var params = execution.getJobParameters();
            provider = Provider.valueOf(params.getString("provider"));
            var mode = Mode.valueOf(params.getString("mode"));
            requestId = params.getString("requestId");
            var generation = new Generation(requestId, execution.getId());
            result.putInt("attempts", 0);
            result.putInt("completedCuts", 0);
            run = policy.start(mode, generation);
            if (mode == Mode.GMS) run.checkImageOptions(size, quality);
            if (mode == Mode.GMS && ComicDuo.DOOLY_DOUNER.name().equals(params.getString("artwork"))) {
                prepareDoodle(result);
            }
            saved = checkpoints.load(requestId, mode == Mode.GMS ? guard.steps(generation) : List.of(), mode == Mode.GMS);
            result.putInt("reusedCuts", saved.panels().size());
            result.putInt("completedCuts", saved.panels().size());
            var candidates = articles.fetch(provider, params.getLocalDate("date"), run.mode());
            result.putInt("collected", candidates.size());
            // 첫 적격 기사에서 멈춘다. 뒤에 있는 해외 기사의 원문까지 요청하지 않는다.
            for (var candidate : candidates) {
                contribution.incrementReadCount();
                var decision = articles.evaluate(provider, candidate, run.mode());
                if (decision instanceof ArticleDecision.Skipped skip) {
                    contribution.incrementFilterCount();
                    String key = "skip." + skip.reason();
                    result.putInt(key, result.getInt(key, 0) + 1);
                    continue;
                }
                if (!saved.matches(decision)) continue;
                if (mode == Mode.GMS) {
                    var article = decision instanceof ArticleDecision.NewArticle item ? item.article()
                            : ((ArticleDecision.Correction) decision).article();
                    Long prior = guard.otherExecution(article.sourceProvider(), article.sourceArticleKey(),
                            article.sourceRevision(), requestId);
                    if (prior != null) {
                        if (guard.hasInvalidResponse(prior)) {
                            contribution.incrementFilterCount();
                            String key = "skip.INVALID_RESPONSE";
                            result.putInt(key, result.getInt(key, 0) + 1);
                            continue;
                        }
                        result.putLong("retryExecutionId", prior);
                        throw new GenerationCheckpoint.Unavailable("RETRY_REQUIRED");
                    }
                }
                if (saved.fingerprint() == null) checkpoints.select(requestId, decision);
                selected = decision;
                result.putString("selection", decision instanceof ArticleDecision.Correction ? "CORRECTION" : "NEW");
                return;
            }
            if (saved.fingerprint() != null) throw new GenerationCheckpoint.Unavailable("ARTICLE_CHANGED");
            if (candidates.isEmpty()) {
                result.putInt("skip.EMPTY_SOURCE", 1);
            }
            result.putString("result", "NO_CANDIDATE");
            contribution.setExitStatus(new ExitStatus("NO_CANDIDATE"));
        }

        private StoryboardDocument generateStoryboard(String style) {
            if (style != null) {
                return scripts.generate(run, selected, style, ComicDuo.valueOf(style).characterIds(), saved.storyboard());
            }
            // 화풍 키 도입 전 생성한 대본은 당시 공급원별 인물 ID로 검증해야 한다.
            return switch (provider) {
                case POLICY_BRIEFING -> scripts.generate(run, selected, "EDITORIAL",
                        List.of("MINJI", "MARKET_GUIDE"), saved.storyboard());
                case GLOBAL_VOICES -> scripts.generate(run, selected, "RETRO_COMIC",
                        List.of("BAMI"), saved.storyboard());
            };
        }

        void storyboard(StepContribution contribution, ExecutionContext result) {
            try {
                var params = contribution.getStepExecution().getJobExecution().getJobParameters();
                document = generateStoryboard(params.getString("artwork"));
                if (saved.storyboard() == null) {
                    checkpoints.save(requestId, 0, JSON.writeValueAsBytes(document.storyboard()));
                }
            } finally {
                recordAttempts(result);
            }
            contribution.incrementWriteCount(1);
        }

        void images(StepContribution contribution, ExecutionContext result) {
            try {
                stored = panels.generate(run, document, size, quality, reference, saved.panels(),
                        (cut, jpeg) -> checkpoints.save(requestId, cut, jpeg), completed -> {
                    result.putInt("completedCuts", completed);
                    // GMS는 컷마다 커밋되는 사용량을 조회한다. 별도 사용량이 없는 MOCK만 중간 진행률을 저장한다.
                    if (run.mode() == Mode.MOCK) {
                        repository.updateExecutionContext(contribution.getStepExecution().getJobExecution());
                    }
                });
            } finally {
                recordAttempts(result);
            }
            contribution.incrementWriteCount(4);
        }

        // 차단된 요청과 전송 후 실패를 구별하고, 마지막 시도 번호로 완료 장수를 추정하지 않는다.
        private void recordAttempts(ExecutionContext result) {
            if (!run.recordsGmsUsage()) {
                return;
            }
            var id = run.generation();
            var steps = guard.executionSteps(id);
            result.putInt("attempts", steps.size());
            result.putInt("completedCuts", saved.panels().size() + (int) steps.stream()
                    .filter(s -> s.purpose() == Purpose.IMAGE && s.outcome() == Outcome.SUCCESS).count());
        }

        void publish(StepContribution contribution, ExecutionContext result) {
            if (run.mode() == Mode.MOCK) {
                result.putString("result", "MOCK_COMPLETED");
                result.putString("mockDirectory", stored.generationId());
                return;
            }
            var category = provider == Provider.GLOBAL_VOICES ? "GLOBAL" : "POLICY";
            long id = publisher.publishBatch(selected, document, category, stored, run.generation());
            result.putLong("toonId", id);
            result.putString("result", "PUBLISHED");
            contribution.incrementWriteCount(1);
        }
    }

    @FunctionalInterface
    private interface Action {
        void execute(StepContribution contribution, ExecutionContext result) throws IOException;
    }

    private Step step(String name, Action action) {
        // 외부 통신 동안 JDBC 트랜잭션을 유지하지 않는다. 사용량과 게시 트랜잭션은 각각 서비스가 책임진다.
        return new StepBuilder(name, repository).tasklet((contribution, context) -> {
            var execution = contribution.getStepExecution().getJobExecution();
            var result = execution.getExecutionContext();
            try {
                action.execute(contribution, result);
                return RepeatStatus.FINISHED;
            } catch (Exception failure) {
                var reason = reason(failure);
                boolean blocked = failure instanceof AiException || failure instanceof GenerationCheckpoint.Unavailable
                        || failure instanceof StoryboardException e
                        && e.reason() == StoryboardException.Reason.INPUT_LIMIT_EXCEEDED;
                result.putString("result", blocked ? "BLOCKED" : "FAILED");
                result.putString("failedStep", name);
                result.putString("reason", reason);
                if (failure instanceof PanelException e && e.cutNo() > 0) {
                    result.putInt("failedCut", e.cutNo());
                }
                // Spring Batch는 예외를 메타데이터와 로그에 남긴다. 원본 예외의 기사·인증 정보는 전달하지 않는다.
                throw new IllegalStateException(name + " " + reason);
            }
        }).build();
    }

    private static String reason(Exception failure) {
        return switch (failure) {
            case GenerationCheckpoint.Unavailable e -> e.getMessage();
            case AiException e -> e.reason().name();
            case StoryboardException e -> e.reason().name();
            case PanelException e -> e.reason().name();
            case PolicyBriefingException e -> e.reason().name();
            case GlobalVoicesException e -> e.reason().name();
            case IOException e -> "SAMPLE_READ_FAILED";
            default -> "PROCESSING_FAILED";
        };
    }
}
