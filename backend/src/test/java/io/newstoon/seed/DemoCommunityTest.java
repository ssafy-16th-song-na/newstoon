package io.newstoon.seed;

import org.junit.jupiter.api.Test;
import java.util.Map;
import static io.newstoon.seed.SeedExample.JSON;
import static org.junit.jupiter.api.Assertions.*;

class DemoCommunityTest extends InteractionApiFixture {
    private static final String PATH = "/api/users/me/notifications";

    private String login(String name, int status) throws Exception {
        var body = JSON.writeValueAsString(Map.of("email", name + "@example.org", "password", "local-test-only"));
        return send("/api/auth/login", null, body, status).path("accessToken").asString();
    }

    private long unread(String token) throws Exception {
        return send(PATH, token, null, 200).get("items").valueStream().filter(x -> !x.get("read").asBoolean()).count();
    }

    @Test
    void freshDemoAndRepeatedSetup() throws Exception {
        var reader = register("reader");
        db.update("UPDATE users SET role = 'ADMIN' WHERE email = 'second@example.org'");
        DemoCommunity.install(db);
        var admin = login("second", 200);
        var other = login("demo-second", 200);
        var quiet = login("demo-quiet", 200);
        login("demo-paused", 403);
        var notices = send("/api/notices", null, null, 200);
        assertEquals(4, notices.get("totalElements").asInt());
        assertTrue(notices.at("/items/0/isPinned").asBoolean());
        assertEquals(1, send("/api/admin/notices?status=DRAFT", admin, null, 200).get("totalElements").asInt());
        assertEquals(3, unread(reader));
        var inbox = send(PATH, reader, null, 200).get("items");
        var pending = inbox.valueStream().filter(x -> !x.get("read").asBoolean()).toList();
        assertTrue(pending.get(0).get("id").asString().startsWith("notice-"));
        assertTrue(pending.get(1).get("timeAgo").asString().endsWith("18:00"));
        assertTrue(pending.get(2).get("timeAgo").asString().endsWith("07:00"));
        for (int index : new int[]{1, 1, 0, 2}) {
            var item = pending.get(index);
            String path = index == 0 ? "/api/notices/" + item.get("noticeId").asString()
                    : TOONS + item.get("toonId").asString();
            send(path, reader, null, 200);
            send(PATH + "/read", reader, "{\"ids\":[\"" + item.get("id").asString() + "\"]}", 200);
            assertEquals(index == 1 ? 2 : index == 0 ? 1 : 0, unread(reader));
        }
        DemoCommunity.install(db);
        assertEquals(0, unread(reader));
        assertEquals(6, unread(other));
        assertEquals(0, unread(quiet));
        assertEquals(5, send("/api/admin/notices", admin, null, 200).get("totalElements").asInt());
    }
}
