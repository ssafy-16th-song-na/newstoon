package io.newstoon.seed;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** 등록 규격 확인용 합성 본문과 도형 이미지. 공개용 기사나 이용 허락의 근거로 사용하지 않는다. */
final class SeedExample {
    static final JsonMapper JSON = JsonMapper.builder().build();

    private SeedExample() { }

    static Path policy(Path root, String revision) throws IOException {
        return policy(root, revision, "onnuri");
    }

    private static Path policy(Path root, String revision, String name) throws IOException {
        var doc = resource("/comic-generation/examples/" + name + ".json");
        var source = (ObjectNode) doc.at("/request/article");
        source.put("sourceRevision", revision);
        var body = source.path("evidence").valueStream().map(f -> f.path("text").asString())
                .collect(Collectors.joining("\n"));
        return write(root.resolve("policy/" + name), doc, "POLICY", body, null);
    }

    static void forEvidence(Path root) throws IOException {
        policy(root, "14", "product-passport");
        global(root, "https://globalvoices.org/?p=861534");
    }

    static Path global(Path root) throws IOException {
        return global(root, "urn:sample:1");
    }

    private static Path global(Path root, String key) throws IOException {
        var doc = resource("/comic-generation/examples/onnuri.json");
        var source = (ObjectNode) resource("/contracts/examples/global-voices.json").path("source");
        source.remove("adaptation");
        source.put("articleId", key).putNull("sourceRevision");
        var facts = List.of(
                "Rajab began human rights work in Bahrain in the late 1980s.",
                "In 2002 he co-founded the Bahrain Center for Human Rights.",
                "The following year he founded an organization to protect migrant workers.",
                "In 2011 he took a leading role in establishing the Gulf Centre for Human Rights.");
        var evidence = source.putArray("evidence");
        for (String fact : facts) {
            evidence.addObject().put("evidenceId", "F" + evidence.size()).put("text", fact);
        }
        ((ObjectNode) doc.get("request")).set("article", source);
        doc.set("storyboard", resource("/storyboard/global-voices.json"));
        var body = String.join(" ", facts);
        var page = """
                <head><link rel="canonical" href="%s"><meta property="og:title" content="%s"></head>
                <div class="full-article"><div class="entry-container"><div class="entry">%s</div></div></div>
                <div class="postfooter-credits">
                  <div class="contributor-name"><b class="credit-label">Written by</b>
                    <a class="user-link">%s</a></div>
                  <div class="license"><a rel="license" href="https://creativecommons.org/licenses/by/3.0/">CC</a></div>
                </div>
                """.formatted(source.get("url").asString(), source.get("title").asString(), body,
                source.get("author").asString());
        return write(root.resolve("global-voices/rajab"), doc, "GLOBAL", body, page);
    }

    private static Path write(Path dir, ObjectNode doc, String category, String body, String page) throws IOException {
        Files.createDirectories(dir);
        var source = doc.at("/request/article");
        var input = JSON.createObjectNode().put("category", category);
        if (page != null) {
            input.put("rightsHtml", page);
        }
        var article = input.putObject("article");
        for (String field : List.of("sourceProvider", "sourceRevision", "title", "publisher", "author", "publishedDate")) {
            article.set(field, source.get(field));
        }
        article.set("sourceArticleKey", source.get("articleId"));
        article.set("sourceLang", source.get("language"));
        article.set("sourceUrl", source.get("url"));
        article.set("licenseCode", source.at("/license/code"));
        article.set("licenseUrl", source.at("/license/url"));
        article.put("body", body);
        var writer = JSON.writerWithDefaultPrettyPrinter();
        Files.write(dir.resolve("article.json"), writer.writeValueAsBytes(input));
        Files.write(dir.resolve("storyboard.json"), writer.writeValueAsBytes(doc));
        for (int i = 1; i <= 4; i++) {
            var image = new BufferedImage(1080, 1920, BufferedImage.TYPE_INT_RGB);
            var g = image.createGraphics();
            g.setColor(page == null ? new Color(0xF4EAD8) : new Color(0xD2EAE8));
            g.fillRect(0, 0, 1080, 1920);
            g.setColor(new Color(0x225066));
            for (int n = 0; n < i; n++) {
                g.fillOval(120 + 220 * n, 900, 180, 180);
            }
            g.dispose();
            assertTrue(ImageIO.write(image, "jpg", dir.resolve("0" + i + ".jpg").toFile()));
        }
        return dir;
    }

    static ObjectNode resource(String path) throws IOException {
        try (var in = SeedExample.class.getResourceAsStream(path)) {
            return (ObjectNode) JSON.readTree(Objects.requireNonNull(in));
        }
    }
}
