package io.newstoon.notice;

import io.newstoon.notice.Notice.Category;
import io.newstoon.notice.Notice.Status;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
class NoticeService {
    record Page(List<Notice> items, int page, int size, long totalElements, boolean hasNext) { }
    static final class NotFound extends RuntimeException { }

    private final NoticeMapper notices;

    NoticeService(NoticeMapper notices) {
        this.notices = notices;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page page(Status status, Category category, String q, int page, int size) {
        long offset = (long) page * size;
        long total = notices.count(status, category, q);
        List<Notice> items = offset >= total ? List.of() : notices.list(status, category, q, size, offset);
        return new Page(items, page, size, total, offset + items.size() < total);
    }

    @Transactional
    public Notice published(long id, boolean countView) {
        var notice = countView ? notices.viewPublished(id) : notices.findPublished(id);
        return notice.orElseThrow(NotFound::new);
    }

    public Notice detail(long id) {
        return notices.find(id).orElseThrow(NotFound::new);
    }

    @Transactional
    public Notice create(NoticeRequest request) {
        return notices.insert(request);
    }

    @Transactional
    public Notice edit(long id, NoticeRequest request) {
        requireOne(notices.edit(id, request));
        return detail(id);
    }

    @Transactional
    public Notice changeStatus(long id, Status status) {
        requireOne(notices.changeStatus(id, status));
        return detail(id);
    }

    @Transactional
    public Notice changePin(long id, boolean pinned) {
        requireOne(notices.changePin(id, pinned));
        return detail(id);
    }

    @Transactional
    public void delete(long id) {
        requireOne(notices.delete(id));
    }

    private static void requireOne(int affected) {
        if (affected != 1) throw new NotFound();
    }
}
