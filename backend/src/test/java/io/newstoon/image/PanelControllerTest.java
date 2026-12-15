package io.newstoon.image;

import io.newstoon.NewsToonApplication;
import io.newstoon.persistence.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.Banner;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.env.StandardEnvironment;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class PanelControllerTest {
    @Test
    void exposesOnlyPublishedCompleteGenerations(@TempDir Path root) throws Exception {
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        try (var app = new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).bannerMode(Banner.Mode.OFF)
                .properties("logging.level.root=WARN", "spring.config.location=classpath:/,classpath:/config/")
                .run("--server.port=0", "--NEWSTOON_UPLOAD_ROOT=" + root);
             var http = HttpClient.newHttpClient()) {
            var base = URI.create("http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port"));
            var store = app.getBean(PanelStore.class);
            var image = MockPanel.render(1);
            var files = store.storePrepared(List.of(image, image, image, image));
            var urls = files.imageUrls();
            assertEquals(404, get(http, base.resolve(urls.getFirst())).statusCode());

            var articles = app.getBean(ArticleMapper.class);
            articles.insert(new Article("POLICY_BRIEFING", "42", "1", "KO", "기사", "기사 본문", "기관", null,
                    LocalDate.of(2026, 12, 9), "https://www.korea.kr/news/policyNewsView.do?newsId=42",
                    "KOGL_1", "https://www.kogl.or.kr/info/licenseType1.do"));
            long articleId = articles.findIdBySource("POLICY_BRIEFING", "42").orElseThrow();
            var cuts = IntStream.rangeClosed(1, 4).mapToObj(i ->
                    new NewsToonCut(i, urls.get(i - 1), "설명", "NARRATION", null, "자막", null)).toList();
            app.getBean(NewsToonRepository.class).save(
                    new NewsToon(articleId, "제목", "요약", "POLICY", "재구성"), cuts);

            for (String url : urls) {
                var response = get(http, base.resolve(url));
                assertEquals(200, response.statusCode());
                assertEquals("image/jpeg", response.headers().firstValue("Content-Type").orElseThrow());
                assertArrayEquals(image, response.body());
            }
            var first = urls.getFirst();
            for (String name : List.of("05.jpg", "00.jpg", "01.png", "01.jpg.bak", "metadata.json")) {
                assertEquals(404, get(http, base.resolve(first.replace("01.jpg", name))).statusCode());
            }
            var fourth = root.resolve("images/toons").resolve(files.generationId()).resolve("04.jpg");
            Files.write(fourth, new byte[image.length]);
            assertEquals(404, get(http, base.resolve(first)).statusCode());
            Files.delete(fourth);
            assertEquals(404, get(http, base.resolve(first)).statusCode());
        }
    }

    private static HttpResponse<byte[]> get(HttpClient client, URI uri) throws Exception {
        var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofByteArray());
    }
}
