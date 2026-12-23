package io.newstoon.seed;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.node.ObjectNode;

import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static io.newstoon.seed.SeedExample.JSON;
import static org.junit.jupiter.api.Assertions.*;

class VariantApiTest extends InteractionApiFixture {
    private static final String SELECT = "?styleKey=RETRO_COMIC";
    private static final String BODY = "{\"styleKey\":\"RETRO_COMIC\"}";
    private String path;

    @BeforeEach
    void clear() {
        path = TOONS + policy + "/variants";
        db.update("DELETE FROM newstoon_variant");
    }

    @Test
    void catalogValidationAndMissingProcessorNeverStartAPaidRequest() throws Exception {
        var catalog = send("/api/styles", null, null, 200);
        assertEquals(8, catalog.path("styles").size());
        assertEquals(12, catalog.path("characters").size());
        assertEquals(List.of("DOYUN", "SEOYUN"), JSON.treeToValue(catalog.at("/defaultCharacterIds/HAND_DRAWN"), List.class));
        assertEquals(List.of("JUN", "RUBY"), JSON.treeToValue(catalog.at("/defaultCharacterIds/YELLOW_SITCOM"), List.class));
        assertEquals(List.of("TORI", "GOMI"), JSON.treeToValue(catalog.at("/defaultCharacterIds/TORI_CLAY"), List.class));
        assertEquals(List.of("DOUNER", "DOOLY"), JSON.treeToValue(catalog.at("/defaultCharacterIds/DOOLY_DOUNER"), List.class));
        assertEquals(3, catalog.path("dailyCustomLimit").asInt());
        assertFalse(catalog.path("localConfigured").asBoolean());
        send(path, null, BODY, 401);
        send(path + SELECT, "invalid", null, 401);
        send(path + SELECT + SELECT.replace('?', '&'), null, null, 400);
        send(path + "?styleKey=UNKNOWN", null, null, 400);
        send(TOONS + "9223372036854775808/variants" + SELECT, null, null, 400);
        send(TOONS + "1/variants" + SELECT, null, null, 404);
        for (String input : List.of("{}", "{\"styleKey\":\"CUSTOM\"}",
                "{\"styleKey\":\"CUSTOM\",\"customPrompt\":\"   \"}",
                "{\"styleKey\":\"CUSTOM\",\"customPrompt\":\"" + "나".repeat(61) + "\"}",
                "{\"styleKey\":\"CUSTOM\",\"customPrompt\":\"<a>\"}",
                "{\"styleKey\":\"EDITORIAL\",\"customPrompt\":\"내용\"}",
                "{\"styleKey\":\"RETRO_COMIC\",\"characterIds\":[\"BAMI\",\"BAMI\"]}",
                "{\"styleKey\":\"RETRO_COMIC\",\"characterIds\":[\"UNKNOWN\"]}",
                "{\"styleKey\":\"RETRO_COMIC\",\"mode\":\"GMS\"}",
                "{\"styleKey\":\"EDITORIAL\",\"styleKey\":\"CUSTOM\"}")) {
            send(path, first, input, 400);
        }
        send(path + SELECT, null, null, 409);
        assertEquals("VARIANT_UNAVAILABLE", send(path, first, BODY, 409).path("code").asString());
        send(path, first, "{\"styleKey\":\"CUSTOM\",\"customPrompt\":\"고양이 기자\"}", 409);
        assertEquals(0, count("variant_daily"));
        assertEquals(0, count("newstoon_variant"));
        assertEquals(0, count("ai_usage"));
    }

    private int count(String table) {
        return db.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private Path prepare(Path root, boolean overseas) throws Exception {
        var dir = overseas ? SeedExample.global(root) : SeedExample.policy(root, "1");
        var file = dir.resolve("storyboard.json");
        var doc = JSON.readTree(Files.readAllBytes(file));
        var style = SeedExample.resource("/comic-generation/presets.json").path("styles").get(3);
        ((ObjectNode) doc.get("request")).set("style", style);
        Files.write(file, JSON.writeValueAsBytes(doc));
        Files.writeString(dir.resolve("variant.json"), "{\"generationSource\":\"PREGENERATED\",\"promptVersion\":\"v2\"}");
        return dir;
    }

    @Test
    void preparedHitAndCorrectionKeepOriginalSeparate(@TempDir Path temp) throws Exception {
        String original = TOONS + policy;
        var before = send(original, null, null, 200);
        var importer = app.getBean(VariantImporter.class);
        var dir = prepare(temp, false);
        var id = importer.run(dir);
        assertEquals(id, importer.run(dir));
        var view = send(path + SELECT, null, null, 200);
        assertTrue(view.get("cached").asBoolean());
        assertEquals(id, view.get("variantId").asString());
        assertEquals(policy, view.get("toonId").asString());
        assertEquals("PREGENERATED", view.get("generationSource").asString());
        assertEquals(view, send(path, first, BODY, 200));
        assertEquals(1, count("newstoon_variant"));
        assertEquals(4, view.path("cuts").size());
        for (var cut : view.get("cuts")) {
            var url = cut.get("imageUrl").asString();
            assertEquals(200, http.send(request(url, null).build(), HttpResponse.BodyHandlers.discarding()).statusCode());
            send(url.replace("/variants/", "/toons/"), null, null, 404);
        }
        send(path + SELECT + "&characterIds=BAMI&characterIds=YEONDU", null, null, 409);
        assertEquals(before, send(original, null, null, 200));
        assertEquals(0, count("ai_usage"));
        var image = view.at("/cuts/0/imageUrl").asString();
        db.update("UPDATE newstoon_variant SET prompt_version='v1'");
        send(path + SELECT, null, null, 409);
        send(image, null, null, 404);
        db.update("UPDATE newstoon_variant SET prompt_version='v2'");
        var changes = temp.resolve("changes");
        SeedExample.policy(changes, "2");
        assertEquals(1, app.getBean(SeedImporter.class).run(changes).count(SeedImporter.Status.CORRECTED));
        send(path + SELECT, null, null, 409);
        send(image, null, null, 404);
        assertThrows(RuntimeException.class, () -> importer.run(dir));
        assertEquals(4, send(original, null, null, 200).get("cuts").size());
    }

    @Test
    void overseasNullRevisionAndDamagedPanels(@TempDir Path root) throws Exception {
        var dir = prepare(root, true);
        var importer = app.getBean(VariantImporter.class);
        var manifest = dir.resolve("variant.json");
        var valid = Files.readString(manifest);
        Files.writeString(manifest, valid.replace("PREGENERATED", "MOCK"));
        assertThrows(IllegalArgumentException.class, () -> importer.run(dir));
        Files.writeString(manifest, valid.replace("v2", "v1"));
        assertThrows(RuntimeException.class, () -> importer.run(dir));
        assertEquals(0, count("newstoon_variant"));
        Files.writeString(manifest, valid);
        String id = importer.run(dir);
        String overseas = TOONS + global + "/variants" + SELECT;
        String url = send(overseas, null, null, 200).at("/cuts/0/imageUrl").asString();
        Files.writeString(uploads.resolve("images/toons").resolve(id).resolve("04.jpg"), "broken");
        send(overseas, null, null, 409);
        send(url, null, null, 404);
        assertNotEquals(id, importer.run(dir));
        send(overseas, null, null, 200);
        assertEquals(1, count("newstoon_variant"));
    }
}
