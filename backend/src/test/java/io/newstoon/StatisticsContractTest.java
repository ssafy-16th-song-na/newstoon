package io.newstoon;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class StatisticsContractTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final List<String> BANDS = List.of("10s", "20s", "30s", "40s", "50p");

    private record Sample(Map<String, String> profiles, List<Session> sessions) { }
    private record Session(UUID viewSessionId, String authenticatedAs, List<Event> events) { }
    private enum Type { START, FINISH }
    private record Event(String toonId, Type eventType, OffsetDateTime occurredAt, OffsetDateTime receivedAt) {
        Instant arrival() {
            return (receivedAt == null ? occurredAt : receivedAt).toInstant();
        }
    }
    private record Key(UUID session, String toonId) { }
    private record View(LocalDate day, String member, boolean finished) { }
    private record Display(String status, List<Integer> counts, Integer respondents, List<Double> shares) { }
    private record Expected(String toonId, LocalDate from, LocalDate to, int starts, int finishes,
                            Double ratePercent, Integer uniqueMembers, Integer respondents,
                            List<Integer> rawCounts, Display display) { }

    private static <T> T read(String name, Class<T> type) throws IOException {
        try (var input = StatisticsContractTest.class.getResourceAsStream("/contracts/statistics/" + name + ".json")) {
            return JSON.readValue(Objects.requireNonNull(input), type);
        }
    }

    // 회원은 요청 본문이 아니라 시작 요청의 인증 정보로 확정한다.
    private static Map<Key, View> replay(Sample sample, Instant cutoff) {
        var views = new HashMap<Key, View>();
        for (var session : sample.sessions()) {
            var events = session.events().stream().sorted(Comparator.comparing(Event::arrival)).toList();
            for (var event : events) {
                if (event.arrival().isAfter(cutoff)) continue;
                var key = new Key(session.viewSessionId(), event.toonId());
                switch (event.eventType()) {
                    case START -> views.putIfAbsent(key, new View(
                            event.occurredAt().atZoneSameInstant(SEOUL).toLocalDate(), session.authenticatedAs(), false));
                    case FINISH -> views.computeIfPresent(key, (k, v) -> new View(v.day(), v.member(), true));
                }
            }
        }
        return views;
    }

    private static Double percent(int count, int total) {
        return total == 0 ? null : BigDecimal.valueOf(count * 100L)
                .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP).doubleValue();
    }

    private static Display display(int starts, List<Integer> counts) {
        int total = counts.stream().mapToInt(Integer::intValue).sum();
        if (total == 0) return new Display(starts == 0 ? "EMPTY" : "NO_RESPONSES", null, null, null);
        var visible = counts.stream().map(n -> n < 5 ? null : n).toList();
        if (visible.stream().allMatch(Objects::isNull)) return new Display("SUPPRESSED", null, null, null);
        if (visible.contains(null)) return new Display("PARTIAL", visible, null, null);
        return new Display("VISIBLE", visible, total, counts.stream().map(n -> percent(n, total)).toList());
    }

    @Test
    void sessionsMatchTheEventContract() throws IOException {
        var sample = read("sample", Sample.class);
        assertEquals(15, sample.sessions().size());
        var sessionIds = new HashSet<UUID>();
        for (var session : sample.sessions()) {
            assertTrue(sessionIds.add(session.viewSessionId()));
            assertEquals(4, session.viewSessionId().version());
            if (session.authenticatedAs() != null) {
                assertTrue(sample.profiles().containsKey(session.authenticatedAs()));
            }
            var starts = new HashMap<String, Instant>();
            for (var event : session.events()) {
                assertTrue(Set.of("101", "102").contains(event.toonId()));
                assertFalse(event.arrival().isBefore(event.occurredAt().toInstant()));
                if (event.eventType() == Type.START) {
                    starts.putIfAbsent(event.toonId(), event.occurredAt().toInstant());
                } else {
                    assertTrue(starts.containsKey(event.toonId()));
                    assertFalse(event.occurredAt().toInstant().isBefore(starts.get(event.toonId())));
                }
            }
        }
        assertTrue(sample.profiles().values().stream().allMatch(b -> b == null || BANDS.contains(b)));
    }

    @Test
    void sampleMatchesPeriodTotalsAndAgeDisclosure() throws IOException {
        var sample = read("sample", Sample.class);
        var views = replay(sample, Instant.MAX);
        assertEquals(35, sample.sessions().stream().mapToInt(s -> s.events().size()).sum());
        assertEquals(22, views.size());
        var expected = read("expected", Expected[].class);
        assertEquals(11, expected.length);
        for (var row : expected) {
            var selected = views.entrySet().stream()
                    .filter(e -> row.toonId() == null || row.toonId().equals(e.getKey().toonId()))
                    .map(Map.Entry::getValue)
                    .filter(v -> !v.day().isBefore(row.from()) && !v.day().isAfter(row.to()))
                    .toList();
            int finished = (int) selected.stream().filter(View::finished).count();
            assertEquals(row.starts(), selected.size(), row::toString);
            assertEquals(row.finishes(), finished, row::toString);
            assertEquals(row.ratePercent(), percent(finished, selected.size()), row::toString);
            if (row.toonId() == null) continue;

            var members = selected.stream().map(View::member).filter(Objects::nonNull).distinct().toList();
            var answers = members.stream().map(sample.profiles()::get).filter(Objects::nonNull).toList();
            var counts = BANDS.stream().map(b -> Collections.frequency(answers, b)).toList();
            assertEquals(row.uniqueMembers(), members.size(), row::toString);
            assertEquals(row.respondents(), answers.size(), row::toString);
            assertEquals(row.rawCounts(), counts, row::toString);
            assertEquals(row.display(), display(selected.size(), counts), row::toString);
        }
    }

    @Test
    void lateFinishChangesOnlyTheStartDay() throws IOException {
        var sample = read("sample", Sample.class);
        var before = replay(sample, Instant.parse("2026-12-09T20:00:00Z"));
        var after = replay(sample, Instant.MAX);
        var key = new Key(sample.sessions().getFirst().viewSessionId(), "102");
        var day = LocalDate.of(2026, 12, 9);
        assertEquals(new View(day, "m1", false), before.get(key));
        assertEquals(new View(day, "m1", true), after.get(key));
        assertEquals(17, before.values().stream().filter(v -> v.day().equals(day)).count());
        assertEquals(8, before.values().stream().filter(v -> v.day().equals(day) && v.finished()).count());
    }

    @Test
    void oneSmallGroupAlsoHidesTheDenominatorAndAllShares() {
        assertEquals(new Display("PARTIAL", Arrays.asList(5, 5, 5, 5, null), null, null),
                display(24, List.of(5, 5, 5, 5, 4)));
        var counts = List.of(5, 5, 5, 5, 5);
        assertEquals(new Display("VISIBLE", counts, 25, Collections.nCopies(5, 20.0)), display(25, counts));
    }
}
