package io.newstoon.feed;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Objects;

@Service
class ViewEventService {
    enum Type { START, FINISH }
    enum Result { ACCEPTED, NOT_FOUND, SESSION_CONFLICT, INVALID_ORDER }
    record Event(String viewSessionId, Type eventType, OffsetDateTime occurredAt) { }

    private final FeedService feed;
    private final ViewEventMapper events;

    ViewEventService(FeedService feed, ViewEventMapper events) {
        this.feed = feed;
        this.events = events;
    }

    @Transactional
    public Result record(long toonId, Long userId, Event event) {
        // 공개 조건과 같은 기사의 순서·중복 검사를 하나의 트랜잭션에서 처리한다.
        if (!feed.lockPublished(toonId)) return Result.NOT_FOUND;
        String sessionId = event.viewSessionId();
        var existing = events.session(sessionId);
        if (existing.isPresent() && !Objects.equals(existing.get().userId(), userId)) {
            return Result.SESSION_CONFLICT;
        }
        if (event.eventType() == Type.FINISH) {
            var start = events.occurredAt(sessionId, toonId, Type.START);
            if (start.isEmpty() || event.occurredAt().isBefore(start.get().exact())) return Result.INVALID_ORDER;
        } else if (existing.isEmpty() && !claimSession(sessionId, userId)) {
            return Result.SESSION_CONFLICT;
        }
        if (events.occurredAt(sessionId, toonId, event.eventType()).isEmpty()) {
            events.insert(toonId, event);
        }
        return Result.ACCEPTED;
    }

    private boolean claimSession(String sessionId, Long userId) {
        try {
            if (events.createSession(sessionId, userId) == 1) return true;
        } catch (DuplicateKeyException concurrentStart) {
            // H2는 중복 키 예외, PostgreSQL은 ON CONFLICT로 삽입 건수 0을 반환한다.
        }
        return Objects.equals(events.session(sessionId).orElseThrow().userId(), userId);
    }
}
