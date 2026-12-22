package io.newstoon.seed;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;

import java.net.InetSocketAddress;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static io.newstoon.seed.SeedExample.JSON;
import static org.junit.jupiter.api.Assertions.*;

class LocalVariantApiTest extends InteractionApiFixture {
    private HttpServer processor;
    private final AtomicInteger calls = new AtomicInteger();
    private final List<String> images = new ArrayList<>();
    private String board;
    private String path;
    private volatile String mode;
    private volatile boolean receivedAuthorization;

    @Override
    String[] extraSettings() throws Exception {
        processor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        processor.createContext("/variants", exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                receivedAuthorization |= exchange.getRequestHeaders().containsKey("Authorization");
                var input = JSON.readTree(exchange.getRequestBody().readAllBytes());
                var request = input.get("request");
                if ("UNSUPPORTED".equals(mode)) {
                    exchange.sendResponseHeaders(422, -1);
                    return;
                }
                if ("REDIRECT".equals(mode)) {
                    exchange.getResponseHeaders().set("Location", "/variants");
                    exchange.sendResponseHeaders(307, -1);
                    return;
                }
                if ("CORRECTION".equals(mode)) {
                    db.update("UPDATE article SET source_revision = '2' WHERE source_provider = 'POLICY_BRIEFING'");
                }
                String result = board;
                if ("BAMI".equals(request.at("/characters/0/characterId").asString())) {
                    result = board.replace("MINJI", "BAMI").replace("MARKET_GUIDE", "YEONDU");
                }
                if ("INVALID_CAST".equals(mode)) result = result.replace("BAMI", "UNKNOWN");
                var panels = new ArrayList<>(images);
                if ("BROKEN".equals(mode)) panels.set(3, "AAAA");
                if ("PARTIAL".equals(mode)) panels.removeLast();
                var output = JSON.writeValueAsBytes(Map.of(
                        "generationSource", List.of("MOCK", "GMS").contains(mode) ? mode : "LOCAL",
                        "promptVersion", "OLD".equals(mode) ? "v1" : input.get("promptVersion").asString(),
                        "storyboard", JSON.readTree(result), "images", panels));
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, output.length);
                exchange.getResponseBody().write(output);
            }
        });
        processor.start();
        return new String[]{"NEWSTOON_VARIANT_LOCAL_PORT=" + processor.getAddress().getPort()};
    }

    @BeforeAll
    void prepare() throws Exception {
        var dir = uploads.getParent().resolve("seed/policy/onnuri");
        board = JSON.readTree(Files.readAllBytes(dir.resolve("storyboard.json"))).get("storyboard").toString();
        for (int i = 1; i <= 4; i++) {
            images.add(Base64.getEncoder().encodeToString(Files.readAllBytes(dir.resolve("0" + i + ".jpg"))));
        }
        path = TOONS + policy + "/variants";
    }

    @BeforeEach
    void clear() {
        db.update("DELETE FROM newstoon_variant");
        db.update("DELETE FROM variant_daily");
        mode = "SUCCESS";
        calls.set(0);
    }

    @AfterEach
    void noPaidUsage() {
        assertFalse(receivedAuthorization);
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM ai_usage", Integer.class));
    }

    @AfterAll
    void shutdown() {
        if (processor != null) processor.stop(0);
    }

    private String custom(String text) {
        return JSON.writeValueAsString(Map.of("styleKey", "CUSTOM", "customPrompt", text));
    }

    @Test
    void preparedVariantWinsEvenWithProcessorEnabled() throws Exception {
        var dir = uploads.getParent().resolve("prepared");
        var source = SeedExample.policy(dir, "1");
        Files.writeString(source.resolve("variant.json"),
                "{\"generationSource\":\"PREGENERATED\",\"promptVersion\":\"v2\"}");
        String id = app.getBean(VariantImporter.class).run(source);
        var response = send(path, first, "{\"styleKey\":\"EDITORIAL\"}", 200);
        assertEquals(id, response.get("variantId").asString());
        assertEquals("PREGENERATED", response.get("generationSource").asString());
        assertEquals(0, calls.get());
    }

    @Test
    void sameSelectionIsSharedButDifferentCastIsANewGeneration() throws Exception {
        String preset = "{\"styleKey\":\"RETRO_COMIC\"}";
        var before = send(TOONS + policy, null, null, 200);
        send(path + "?styleKey=RETRO_COMIC", null, null, 409);
        assertEquals(0, calls.get());
        var created = send(path, first, preset, 201);
        assertEquals("LOCAL", created.get("generationSource").asString());
        assertFalse(created.get("cached").asBoolean());
        assertEquals(created.get("variantId"), send(path, second, preset, 200).get("variantId"));
        var changed = send(path, first,
                "{\"styleKey\":\"RETRO_COMIC\",\"characterIds\":[\"BAMI\",\"YEONDU\"]}", 201);
        assertNotEquals(created.get("variantId"), changed.get("variantId"));
        assertEquals("밤이", changed.at("/cuts/0/speakerName").asString());
        var result = send(path + "?styleKey=RETRO_COMIC&characterIds=BAMI&characterIds=YEONDU", null, null, 200);
        assertEquals(changed.get("variantId"), result.get("variantId"));
        assertEquals(2, calls.get());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM variant_daily", Integer.class));
        assertEquals(before, send(TOONS + policy, null, null, 200));
    }

    @Test
    void onlySuccessfulNewCustomResultsConsumeTheOwnersKoreanDay() throws Exception {
        var firstResult = send(path, first, custom("  고양이  기자 "), 201);
        String image = firstResult.at("/cuts/0/imageUrl").asString();
        send(image, null, null, 404);
        send(image, second, null, 404);
        assertEquals(200, http.send(request(image, first).build(), HttpResponse.BodyHandlers.discarding()).statusCode());
        assertFalse(firstResult.toString().contains("고양이"));
        send(path, first, custom("강아지"), 201);
        send(path, first, custom("가".repeat(60)), 201);
        var hit = send(path, first, custom("고양이 기자"), 200);
        assertEquals(firstResult.get("variantId"), hit.get("variantId"));
        assertEquals("CUSTOM_LIMIT_EXCEEDED", send(path, first, custom("연필"), 429).get("code").asString());
        assertEquals(3, calls.get());
        assertEquals(3, db.queryForObject("SELECT used_count FROM variant_daily WHERE usage_day = ?", Integer.class,
                LocalDate.now(ZoneId.of("Asia/Seoul"))));
        var other = send(path, second, custom("고양이 기자"), 201);
        assertNotEquals(firstResult.get("variantId"), other.get("variantId"));
        db.update("UPDATE variant_daily SET usage_day = ?", LocalDate.now(ZoneId.of("Asia/Seoul")).minusDays(1));
        send(path, first, custom("연필"), 201);
        assertEquals(5, calls.get());
    }

    @Test
    void incompleteInvalidOrNonLocalResultsNeverSpendQuotaOrChangePublicPanels() throws Exception {
        var original = send(TOONS + policy, null, null, 200);
        long before = folderCount();
        for (String scenario : List.of("MOCK", "GMS", "OLD", "PARTIAL", "BROKEN", "INVALID_CAST", "REDIRECT", "UNSUPPORTED")) {
            mode = scenario;
            send(path, first, custom("색연필"), scenario.equals("UNSUPPORTED") ? 409 : 502);
        }
        assertEquals(8, calls.get());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM variant_daily", Integer.class));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM newstoon_variant", Integer.class));
        assertEquals(before, folderCount());
        try (var staged = Files.list(uploads.resolve(".staging"))) {
            assertEquals(0, staged.count());
        }
        assertEquals(original, send(TOONS + policy, null, null, 200));
        mode = "SUCCESS";
        send(path, first, custom("색연필"), 201);
    }

    private long folderCount() throws Exception {
        try (var dirs = Files.list(uploads.resolve("images/toons"))) {
            return dirs.count();
        }
    }

    @Test
    void revisionChangedWhileWaitingForProcessorDiscardsTheResult() throws Exception {
        long before = folderCount();
        mode = "CORRECTION";
        try {
            send(path, first, custom("수채화"), 409);
            assertEquals(1, calls.get());
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM newstoon_variant", Integer.class));
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM variant_daily", Integer.class));
            assertEquals(before, folderCount());
        } finally {
            db.update("UPDATE article SET source_revision = '1' WHERE source_provider = 'POLICY_BRIEFING'");
        }
    }

    @Test
    void concurrentIdenticalRequestsGenerateOnceAndRaceForLastSlotCannotOverspend() throws Exception {
        assertEquals(List.of(200, 201), race("라디오", "라디오"));
        assertEquals(1, calls.get());
        send(path, first, custom("색연필"), 201);
        assertEquals(List.of(201, 429), race("수채화", "유화"));
        assertEquals(3, calls.get());
        assertEquals(3, db.queryForObject("SELECT used_count FROM variant_daily", Integer.class));
    }

    private List<Integer> race(String left, String right) throws Exception {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var barrier = new java.util.concurrent.CyclicBarrier(2);
            var results = List.of(left, right).stream().map(text -> pool.submit(() -> {
                var post = request(path, first).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(custom(text))).build();
                barrier.await(5, java.util.concurrent.TimeUnit.SECONDS);
                return http.send(post, HttpResponse.BodyHandlers.discarding()).statusCode();
            })).toList();
            int one = results.getFirst().get();
            int two = results.getLast().get();
            return List.of(Math.min(one, two), Math.max(one, two));
        }
    }
}
