package io.newstoon.notice;

import io.newstoon.feed.FeedService;
import io.newstoon.persistence.UserMapper.Profile;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/users/me/notifications")
public class NotificationController {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm");
    private final NotificationMapper mapper;
    private final FeedService feed;

    NotificationController(NotificationMapper mapper, FeedService feed) {
        this.mapper = mapper;
        this.feed = feed;
    }

    record Item(String id, String title, String body, String timeAgo, String toonId, String noticeId, boolean read) { }
    record Inbox(boolean enabled, List<Item> items) { }

    // H2 stores local wall time without a zone. Round up to the first Korean edition after publication.
    private static LocalDateTime seoul(LocalDateTime timestamp) {
        return timestamp.atZone(ZoneId.systemDefault()).withZoneSameInstant(SEOUL).toLocalDateTime();
    }

    private static LocalDateTime edition(LocalDateTime published) {
        var morning = published.toLocalDate().atTime(7, 0);
        var evening = published.toLocalDate().atTime(18, 0);
        if (!published.isAfter(morning)) return morning;
        if (!published.isAfter(evening)) return evening;
        return morning.plusDays(1);
    }

    @GetMapping
    public Inbox list(@AuthenticationPrincipal Profile user) {
        long userId = Long.parseLong(user.userId());
        if (!mapper.enabled(userId)) return new Inbox(false, List.of());
        var now = LocalDateTime.now(SEOUL);
        var items = new ArrayList<Item>();
        var read = mapper.read(userId);
        for (var story : mapper.stories()) {
            var issue = edition(seoul(story.publishedAt()));
            if (issue.isAfter(now) || !feed.isPublished(Long.parseLong(story.id()))) continue;
            String key = "toon-" + story.id();
            items.add(new Item(key, (issue.getHour() == 7 ? "조간" : "석간") + " · 새 뉴스툰",
                    story.title(), FORMAT.format(issue), story.id(), null, read.contains(key)));
        }
        for (var notice : mapper.notices()) {
            var time = seoul(notice.publishedAt());
            if (time.isAfter(now)) continue;
            String key = "notice-" + notice.id();
            items.add(new Item(key, "서비스 공지", notice.title(), FORMAT.format(time),
                    null, notice.id(), read.contains(key)));
        }
        items.sort(Comparator.comparing(Item::timeAgo).thenComparing(Item::id).reversed());
        return new Inbox(true, List.copyOf(items));
    }

    // Mark only items actually displayed. A new issue may have arrived since the user opened the list.
    @PostMapping("/read")
    @Transactional
    public ResponseEntity<?> read(@AuthenticationPrincipal Profile user, @RequestBody JsonNode body) {
        var ids = body.path("ids");
        if (body.size() != 1 || !ids.isArray() || ids.isEmpty()) return invalid();
        var inbox = list(user);
        var available = new HashSet<String>();
        for (var item : inbox.items()) available.add(item.id());
        var selected = new TreeSet<String>();
        for (var id : ids) {
            if (!id.isString() || !available.contains(id.asString()) || !selected.add(id.asString())) return invalid();
        }
        for (var id : selected) mapper.mark(Long.parseLong(user.userId()), id);
        return ResponseEntity.ok(Map.of("readIds", selected));
    }

    private static ResponseEntity<?> invalid() {
        return ResponseEntity.badRequest().body(Map.of("message", "알림 목록을 새로 확인해 주세요."));
    }
}
