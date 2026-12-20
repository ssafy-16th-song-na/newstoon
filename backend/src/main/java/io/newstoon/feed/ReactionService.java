package io.newstoon.feed;

import io.newstoon.feed.ReactionMapper.State;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
class ReactionService {
    enum Kind { LIKE, BOOKMARK }

    private final FeedService feed;
    private final ReactionMapper reactions;

    ReactionService(FeedService feed, ReactionMapper reactions) {
        this.feed = feed;
        this.reactions = reactions;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<State> state(long userId, long toonId) {
        return feed.isPublished(toonId) ? reactions.state(userId, toonId) : Optional.empty();
    }

    @Transactional(readOnly = true)
    public Optional<ReactionMapper.Poll> poll(long userId, long toonId) {
        return feed.isPublished(toonId) ? Optional.of(reactions.poll(userId, toonId)) : Optional.empty();
    }

    @Transactional
    public Optional<ReactionMapper.Poll> vote(long userId, long toonId, String choice) {
        if (!feed.lockPublished(toonId)) return Optional.empty();
        reactions.vote(userId, toonId, choice);
        return Optional.of(reactions.poll(userId, toonId));
    }

    @Transactional
    public Optional<State> toggle(long userId, long toonId, Kind kind) {
        // 첫 요청 때는 잠글 반응 행이 없다. 같은 작품의 변경과 집계를 작품 행 기준으로 직렬화한다.
        if (!feed.lockPublished(toonId)) {
            return Optional.empty();
        }
        switch (kind) {
            case LIKE -> {
                if (reactions.removeLike(userId, toonId) == 0) reactions.addLike(userId, toonId);
            }
            case BOOKMARK -> {
                if (reactions.removeBookmark(userId, toonId) == 0) reactions.addBookmark(userId, toonId);
            }
        }
        return reactions.state(userId, toonId);
    }
}
