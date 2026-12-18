package io.newstoon.feed;

import io.newstoon.feed.CommentMapper.Comment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
class CommentService {
    record Page(List<Comment> items, int page, int size, long totalElements, boolean hasNext) { }
    enum Deletion { DELETED, FORBIDDEN, NOT_FOUND }

    private final FeedService feed;
    private final CommentMapper comments;

    CommentService(FeedService feed, CommentMapper comments) {
        this.feed = feed;
        this.comments = comments;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<Page> page(long toonId, Long viewerId, int page, int size) {
        if (!feed.isPublished(toonId)) return Optional.empty();
        long offset = (long) page * size;
        long total = comments.count(toonId);
        List<Comment> items = offset < total ? comments.list(toonId, viewerId, size, offset) : List.of();
        return Optional.of(new Page(items, page, size, total, offset + size < total));
    }

    @Transactional
    public Optional<Comment> add(long toonId, long userId, String content) {
        if (!feed.lockPublished(toonId)) return Optional.empty();
        return Optional.of(comments.insert(toonId, userId, content));
    }

    @Transactional
    public Deletion delete(long commentId, long userId) {
        // 권한은 DELETE 조건에서 검사하고, 변경이 없을 때만 타인 댓글과 없는 댓글을 구분한다.
        if (comments.deleteOwn(commentId, userId) == 1) return Deletion.DELETED;
        return comments.exists(commentId) ? Deletion.FORBIDDEN : Deletion.NOT_FOUND;
    }
}
