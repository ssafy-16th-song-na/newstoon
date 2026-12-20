package io.newstoon.batch;

import io.newstoon.ai.AiUsage;
import io.newstoon.ai.GmsRunGuard;
import io.newstoon.batch.UsageController.Filter;
import io.newstoon.batch.UsageController.Group;
import io.newstoon.batch.UsageMapper.Attempt;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
class UsageReport {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private final UsageMapper mapper;
    private final JobRepository jobs;
    private final GmsRunGuard guard;

    UsageReport(UsageMapper mapper, JobRepository jobs, GmsRunGuard guard) {
        this.mapper = mapper;
        this.jobs = jobs;
        this.guard = guard;
    }

    record Page(Group groupBy, Totals summary, Run execution, List<Row> items,
                int page, int size, int totalElements, boolean hasNext) { }
    record Row(String key, Totals totals, Run execution) { }
    record Run(String executionId, Limit storyboard, Limit images, String blockedReason, List<Call> calls) { }
    record Limit(int allowed, long used, long remaining) { }
    record Call(String purpose, Integer cutNo, String outcome, boolean confirmedNotSent) { }
    record Totals(long attempts, long failed, long pending, long retries, long blocked, long beforeDispatchFailures,
                  Long inputTokens, Long outputTokens, Long totalTokens, Long images,
                  Map<String, String> costs, long unknownCount) { }

    // 배치가 전송 전에 멈춘 경우에만 attempt가 없다. 차단은 유료 요청이나 미확인 비용으로 세지 않는다.
    private record Event(LocalDate day, Long execution, String requestId, String source,
                         Attempt attempt, String blockedReason) {
        String key(Group group) {
            return switch (group) {
                case DAY -> day.toString();
                case EXECUTION -> execution == null ? "UNASSIGNED" : execution.toString();
                case ARTICLE -> attempt == null || attempt.articleId() == null
                        ? "UNSAVED" : attempt.articleId().toString();
                case PURPOSE -> attempt == null ? "UNASSIGNED" : attempt.purpose();
                case MODEL -> attempt == null ? "UNASSIGNED" : attempt.model();
            };
        }

        boolean matches(Filter f) {
            return (f.provider() == null || "GMS".equals(f.provider()) || f.provider().equals(source))
                    && (f.articleId() == null || attempt != null && f.articleId().equals(attempt.articleId()))
                    && (f.purpose() == null || attempt != null && f.purpose().equals(attempt.purpose()))
                    && (f.model() == null || attempt != null && f.model().equals(attempt.model()));
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page read(Filter f) {
        var start = f.from().atStartOfDay(SEOUL);
        var end = f.to().plusDays(1).atStartOfDay(SEOUL);
        List<Event> events = new ArrayList<>();
        for (var a : mapper.attempts(start.toOffsetDateTime(), end.toOffsetDateTime(), f.executionId())) {
            var day = a.startedAt().atZoneSameInstant(SEOUL).toLocalDate();
            events.add(new Event(day, a.executionId(), a.requestId(), a.source(), a, null));
        }
        addStops(events, start, end, f.executionId());
        var filtered = events.stream().filter(e -> e.matches(f)).toList();
        var groups = filtered.stream().collect(Collectors.groupingBy(e -> e.key(f.groupBy())));
        long offset = (long) f.page() * f.size();
        var selected = f.executionId() == null ? null : run(events);
        var rows = groups.keySet().stream().sorted(order(f.groupBy())).skip(offset).limit(f.size())
                .map(key -> {
                    var group = groups.get(key);
                    var quota = f.groupBy() == Group.EXECUTION && selected == null
                            ? run(events.stream().filter(e -> key.equals(e.key(Group.EXECUTION))).toList()) : null;
                    return new Row(key, total(group), quota);
                }).toList();
        return new Page(f.groupBy(), total(filtered), selected, rows, f.page(), f.size(),
                groups.size(), offset + rows.size() < groups.size());
    }

    private static Comparator<String> order(Group group) {
        return switch (group) {
            case DAY -> Comparator.reverseOrder();
            case EXECUTION, ARTICLE -> Comparator.comparingLong(
                    (String key) -> key.startsWith("UN") ? -1 : Long.parseLong(key)).reversed();
            default -> Comparator.naturalOrder();
        };
    }

    private void addStops(List<Event> events, ZonedDateTime start, ZonedDateTime end, Long execution) {
        var local = ZoneId.systemDefault();
        for (long id : mapper.failures(start.withZoneSameInstant(local).toLocalDateTime(),
                end.withZoneSameInstant(local).toLocalDateTime(), execution)) {
            var job = jobs.getJobExecution(id);
            var view = BatchExecutionView.from(job, List.of());
            boolean blocked = "BLOCKED".equals(view.result());
            // 자정 이전 전송 후 다음 날 실패해도 전송 전 실패로 중복 기록하지 않는다.
            var request = job.getJobParameters().getString("requestId");
            if (!blocked && !guard.executionSteps(new AiUsage.Generation(request, id)).isEmpty()) continue;
            var time = view.endedAt() == null ? view.createdAt() : view.endedAt();
            events.add(new Event(time.atZone(local).withZoneSameInstant(SEOUL).toLocalDate(),
                    id, request, view.generation().provider().name(), null,
                    blocked ? view.failure().reason() : null));
        }
    }

    // 필터 적용 전의 실행을 기준으로 조회한다. 재개 시 이전 실행에서 이미 성공한 컷도 남은 자리에서 뺀다.
    private Run run(List<Event> events) {
        if (events.isEmpty() || events.getFirst().execution() == null) return null;
        var first = events.getFirst();
        var generation = new AiUsage.Generation(first.requestId(), first.execution());
        var history = guard.steps(generation);
        var current = history.stream().filter(s -> first.execution().equals(s.batchExecutionId())).toList();
        var calls = current.stream().map(s -> new Call(s.purpose().name(), s.cutNo(),
                s.outcome().name(), s.confirmedNotSent())).toList();
        String reason = events.stream().map(Event::blockedReason).filter(Objects::nonNull).findFirst().orElse(null);
        if (reason == null && history.stream().anyMatch(GmsRunGuard.Step::needsReview)) reason = "REVIEW_REQUIRED";
        if (reason == null && history.stream().anyMatch(s -> s.outcome() == AiUsage.Outcome.INVALID_RESPONSE)) {
            reason = "INVALID_RESPONSE";
        }
        return new Run(first.execution().toString(), limit(1, "STORYBOARD", current, history),
                limit(4, "IMAGE", current, history), reason, calls);
    }

    private static Limit limit(int allowed, String purpose, List<GmsRunGuard.Step> current,
                               List<GmsRunGuard.Step> history) {
        long used = current.stream().filter(s -> purpose.equals(s.purpose().name())).count();
        long taken = history.stream().filter(s -> purpose.equals(s.purpose().name()) && !s.confirmedNotSent())
                .map(GmsRunGuard.Step::cutNo).distinct().count();
        return new Limit(allowed, used, Math.max(0, allowed - taken));
    }

    private static Totals total(List<Event> events) {
        var attempts = events.stream().map(Event::attempt).filter(Objects::nonNull).toList();
        long blocked = events.stream().filter(e -> e.blockedReason() != null).count();
        var known = new TreeMap<String, BigDecimal>();
        for (var a : attempts) {
            if (a.cost() != null) known.merge(a.currency(), a.cost(), BigDecimal::add);
        }
        var costs = new TreeMap<String, String>();
        known.forEach((unit, amount) -> costs.put(unit, amount.stripTrailingZeros().toPlainString()));
        return new Totals(attempts.size(),
                attempts.stream().filter(a -> Set.of("REQUEST_FAILED", "INVALID_RESPONSE").contains(a.outcome())).count(),
                attempts.stream().filter(a -> "PENDING".equals(a.outcome())).count(),
                attempts.stream().filter(Attempt::retry).count(), blocked, events.size() - attempts.size() - blocked,
                sum(attempts, Attempt::inputTokens), sum(attempts, Attempt::outputTokens),
                sum(attempts, Attempt::totalTokens), sum(attempts, Attempt::images), costs,
                attempts.stream().filter(a -> a.cost() == null).count());
    }

    private static Long sum(List<Attempt> attempts, Function<Attempt, Integer> field) {
        var values = attempts.stream().map(field).filter(Objects::nonNull).mapToLong(Integer::longValue)
                .summaryStatistics();
        return values.getCount() == 0 ? null : values.getSum();
    }
}
