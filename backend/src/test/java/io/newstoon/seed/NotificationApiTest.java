package io.newstoon.seed;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static io.newstoon.seed.SeedExample.JSON;
import static org.junit.jupiter.api.Assertions.*;

class NotificationApiTest extends InteractionApiFixture {
    private static final String PATH = "/api/users/me/notifications";
    private static final String READ = PATH + "/read";

    private void publish(String id, LocalDateTime korea) {
        var local = korea.atZone(ZoneId.of("Asia/Seoul")).withZoneSameInstant(ZoneId.systemDefault());
        db.update("UPDATE newstoon SET created_at = ? WHERE toon_id = ?", local.toLocalDateTime(), Long.parseLong(id));
    }

    private String selection(String... ids) {
        return JSON.writeValueAsString(Map.of("ids", List.of(ids)));
    }

    @Test
    void editionTimeNoticeVisibilityReadIsolationAndOptOut() throws Exception {
        var day = LocalDate.now(ZoneId.of("Asia/Seoul")).minusDays(3);
        publish(policy, day.atTime(7, 0));
        publish(global, day.atTime(7, 0, 1));
        db.update("""
                INSERT INTO notice(category, title, content, author, status)
                VALUES ('SERVICE', '서비스 안내', '내용', '관리자', 'PUBLISHED'),
                       ('SERVICE', '비공개', '내용', '관리자', 'DRAFT')
                """);
        send(PATH, null, null, 401);
        send(READ, null, selection("toon-" + policy), 401);
        var items = send(PATH, first, null, 200).get("items");
        assertEquals(3, items.size());
        assertEquals("서비스 안내", items.get(0).get("body").asString());
        assertEquals(global, items.get(1).get("toonId").asString());
        assertTrue(items.get(1).get("timeAgo").asString().endsWith("18:00"));
        assertTrue(items.get(2).get("timeAgo").asString().endsWith("07:00"));
        String one = "toon-" + global;
        send(READ, first, selection(one, "notice-9999999"), 400);
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM reader_notification_read", Integer.class));
        send(READ, first, selection(one), 200);
        send(READ, first, selection(one), 200);
        assertTrue(send(PATH, first, null, 200).at("/items/1/read").asBoolean());
        assertFalse(send(PATH, second, null, 200).at("/items/1/read").asBoolean());
        send(READ, first, selection(one, "toon-" + policy, items.get(0).get("id").asString()), 200);
        for (var item : send(PATH, first, null, 200).get("items")) assertTrue(item.get("read").asBoolean());
        publish(global, day.atTime(18, 0, 1));
        assertTrue(send(PATH, first, null, 200).at("/items/1/timeAgo").asString().endsWith("07:00"));
        publish(global, day.plusDays(5).atStartOfDay());
        assertEquals(2, send(PATH, first, null, 200).get("items").size());
        db.update("UPDATE users SET notice_opt_in = FALSE");
        assertTrue(send(PATH, second, null, 200).get("items").isEmpty());
        send(READ, first, selection(one), 400);
    }
}
