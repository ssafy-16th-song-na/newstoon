package io.newstoon.feed;

import io.newstoon.NewsToonApplication;
import io.newstoon.feed.TeamSeed.Art;
import io.newstoon.feed.TeamSeed.Item;
import io.newstoon.feed.TeamSeed.Result;
import io.newstoon.feed.TeamSeed.Variant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class TeamSeedTest {
    @Test
    void rollbackThenImportTwiceWithoutLosingBookmarks(@TempDir Path temp) throws IOException {
        var manifest = Path.of("../fixtures/team/manifest.json");
        var data = JsonMapper.builder().build().readValue(manifest.toFile(), Item[].class);
        assertEquals(11, data.length);
        // CI에는 팀 이미지가 없다. 실제 메타데이터에 테스트용 JPEG를 연결한다.
        var archive = temp.resolve("images.zip");
        var art = writeImages(archive);
        var rows = Arrays.stream(data).map(row -> withImages(row, art)).toList();
        var uploads = temp.resolve("uploads");
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        try (var app = new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).web(WebApplicationType.NONE).bannerMode(Banner.Mode.OFF)
                .run("--spring.config.location=classpath:/,classpath:/config/", "--spring.profiles.active=test",
                        "--logging.level.root=WARN", "--NEWSTOON_UPLOAD_ROOT=" + uploads);
             var zip = new ZipFile(archive.toFile())) {
            var seed = new TeamSeed(app);
            var db = app.getBean(JdbcTemplate.class);
            var feed = app.getBean(FeedService.class);
            var missing = withImages(data[1], new Art(UUID.randomUUID(), art.sha256()));
            var error = assertThrows(IllegalStateException.class, () -> seed.sync(List.of(rows.getFirst(), missing), zip));
            assertTrue(error.getMessage().contains(missing.key()), error::toString);
            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM article", Integer.class));
            try (var dirs = Files.list(uploads.resolve("images/toons"))) {
                assertEquals(0, dirs.count());
            }

            assertEquals(new Result(11, 21, 13, 0), seed.sync(rows, zip));
            db.update("INSERT INTO users (email, password_hash, nickname) VALUES ('reader@example.org', 'test', 'reader')");
            db.update("INSERT INTO user_bookmark (user_id, toon_id) SELECT user_id, MIN(toon_id) FROM users CROSS JOIN newstoon GROUP BY user_id");
            assertEquals(new Result(0, 0, 0, 0), seed.sync(rows, zip));
            assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM user_bookmark", Integer.class));
            assertEquals(25, db.queryForObject("SELECT COUNT(*) FROM article_passage", Integer.class));
            assertEquals(5, feed.page("DOMESTIC", 0, 50, null).totalElements());
            assertEquals(6, feed.page("GLOBAL", 0, 50, null).totalElements());
            try (var dirs = Files.list(uploads.resolve("images/toons"))) {
                assertEquals(32, dirs.count());
            }
        }
    }

    private static Item withImages(Item row, Art art) {
        var variants = row.variants().stream().map(v -> new Variant(v.style(), art)).toList();
        return new Item(row.key(), row.article(), row.category(), row.summary(), row.adaptation(), row.board(),
                row.style(), row.characters(), art, variants, row.documents());
    }

    private static Art writeImages(Path archive) throws IOException {
        var buffer = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1080, 1920, BufferedImage.TYPE_INT_RGB), "jpg", buffer);
        var id = UUID.randomUUID();
        try (var out = new ZipOutputStream(Files.newOutputStream(archive))) {
            for (int i = 1; i <= 4; i++) {
                out.putNextEntry(new ZipEntry("uploads/images/toons/" + id + "/0" + i + ".jpg"));
                buffer.writeTo(out);
                out.closeEntry();
            }
        }
        return new Art(id, Collections.nCopies(4, Art.digest(buffer.toByteArray())));
    }
}
