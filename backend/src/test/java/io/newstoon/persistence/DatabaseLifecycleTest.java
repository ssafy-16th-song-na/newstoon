package io.newstoon.persistence;

import io.newstoon.NewsToonApplication;
import io.newstoon.collection.ArticleEligibility;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static io.newstoon.collection.ArticleDecision.*;
import static io.newstoon.collection.ArticleDecision.SkipReason.*;
import static org.junit.jupiter.api.Assertions.*;

class DatabaseLifecycleTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static ConfigurableApplicationContext start(String... args) {
        return start(new StandardEnvironment(), args);
    }

    private static ConfigurableApplicationContext start(StandardEnvironment environment, String... args) {
        // 개발용 프로필과 DB 접속 정보가 테스트 설정을 덮어쓰지 않게 한다.
        var sources = environment.getPropertySources();
        sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        return new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(environment)
                .web(WebApplicationType.NONE).bannerMode(Banner.Mode.OFF)
                .properties("logging.level.root=WARN", "spring.config.location=classpath:/,classpath:/config/")
                .run(args);
    }

    private static String databaseUrl(ConfigurableApplicationContext context) throws SQLException {
        try (var connection = context.getBean(DataSource.class).getConnection()) {
            return connection.getMetaData().getURL();
        }
    }

    @Test
    void developerOverridesCannotRedirectTestsToFileDatabase(@TempDir Path dir) throws SQLException {
        // JVM 전체 설정을 바꾸지 않고 이 컨텍스트에만 외부 설정을 재현한다.
        var environment = new StandardEnvironment();
        var sources = environment.getPropertySources();
        String env = StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME;
        String jvm = StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME;
        sources.replace(env, new SystemEnvironmentPropertySource(env, Map.of(
                "SPRING_PROFILES_ACTIVE", "local",
                "NEWSTOON_DB_PATH", dir.resolve("developer").toString())));
        sources.replace(jvm, new MapPropertySource(jvm, Map.of(
                "spring.datasource.url", "jdbc:h2:file:" + dir.resolve("override"))));

        try (var context = start(environment)) {
            assertArrayEquals(new String[]{"test"}, context.getEnvironment().getActiveProfiles());
            assertTrue(databaseUrl(context).startsWith("jdbc:h2:mem:"));
        }
        assertFalse(Files.exists(dir.resolve("developer.mv.db")));
        assertFalse(Files.exists(dir.resolve("override.mv.db")));
    }

    @Test
    void testContextsDoNotShareData() throws SQLException {
        try (var first = start(); var second = start()) {
            assertTrue(databaseUrl(first).startsWith("jdbc:h2:mem:"));
            assertNotEquals(databaseUrl(first), databaseUrl(second));
            var users = first.getBean(UserMapper.class);
            assertEquals(1, users.insert("reader@example.org", "test-hash", "독자"));
            assertTrue(second.getBean(UserMapper.class).findByEmail("reader@example.org").isEmpty());
            assertThrows(DuplicateKeyException.class,
                    () -> users.insert("READER@example.org", "another-hash", "다른 독자"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"policy-briefing", "global-voices"})
    void fileDatabaseSurvivesRestart(String example, @TempDir Path dir) throws Exception {
        var path = dir.resolve("data/newstoon");
        String[] args = {"--spring.profiles.active=local", "--NEWSTOON_DB_PATH=" + path};
        var detail = readExample(example);
        var article = articleFrom(detail.get("source"));
        var cuts = cutsFrom(detail);
        NewsToon toon;
        long articleId;
        long toonId;
        try (var local = start(args)) {
            assertTrue(databaseUrl(local).startsWith("jdbc:h2:file:"));
            assertTrue(Files.exists(Path.of(path + ".mv.db")));
            var articles = local.getBean(ArticleMapper.class);
            articleId = saveArticle(articles, article);
            assertThrows(DuplicateKeyException.class, () -> articles.insert(article));
            toon = new NewsToon(articleId, detail.get("title").asString(), detail.get("summary").asString(),
                    detail.get("category").asString(), detail.at("/source/adaptation").asString());
            var toons = local.getBean(NewsToonRepository.class);
            toonId = toons.save(toon, cuts.reversed());
            assertTrue(toonId > 0);
            assertThrows(DuplicateKeyException.class, () -> toons.save(toon, cuts));
            local.getBean(UserMapper.class).insert("reader@example.org", "test-hash", "독자");
        }

        try (var restarted = start(args)) {
            assertEquals(article, restarted.getBean(ArticleMapper.class).findById(articleId).orElseThrow());
            var toons = restarted.getBean(NewsToonRepository.class);
            assertEquals(toonId, toons.findIdByArticle(articleId).orElseThrow());
            assertEquals(toon, toons.findById(toonId).orElseThrow());
            var restoredCuts = toons.findCuts(toonId);
            assertEquals(cuts, restoredCuts);
            assertEquals(detail.get("thumbnailUrl").asString(), restoredCuts.getFirst().imageUrl());
            var reader = restarted.getBean(UserMapper.class).findByEmail("reader@example.org").orElseThrow();
            assertTrue(reader.userId() > 0);
            assertEquals("독자", reader.nickname());
            assertEquals("USER", reader.role());
            assertEquals("test-hash", reader.passwordHash());
            assertFalse(reader.toString().contains("test-hash"));
        }
    }

    @Test
    void existingMembersStartActiveAndKeepSuspensionAfterRestart(@TempDir Path dir) throws SQLException {
        var path = dir.resolve("members");
        try (var db = DriverManager.getConnection("jdbc:h2:file:" + path, "sa", "");
             var statement = db.createStatement()) {
            // #18 적용 전 회원 테이블이 이미 있는 로컬 DB를 재현한다.
            statement.execute("""
                    CREATE TABLE users (
                        user_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                        email VARCHAR_IGNORECASE(254) NOT NULL UNIQUE,
                        password_hash VARCHAR(255) NOT NULL,
                        nickname VARCHAR(100) NOT NULL,
                        role VARCHAR(16) NOT NULL DEFAULT 'USER',
                        preferred_style_key VARCHAR(100),
                        created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);
            statement.execute("INSERT INTO users(email, password_hash, nickname) VALUES ('old@example.org', 'hash', '기존 독자')");
        }
        String[] args = {"--spring.profiles.active=local", "--NEWSTOON_DB_PATH=" + path};
        try (var first = start(args)) {
            var users = first.getBean(UserMapper.class);
            var account = users.findByEmail("old@example.org").orElseThrow();
            assertEquals(UserMapper.Status.ACTIVE, account.status());
            assertEquals(0, account.authVersion());
            assertNull(account.ageGroup());
            assertEquals(account.profile(), users.findActiveProfile(account.userId(), 0).orElseThrow());
            var db = first.getBean(JdbcTemplate.class);
            assertThrows(DataIntegrityViolationException.class,
                    () -> db.update("UPDATE users SET age_group = '60s'"));
            assertEquals(1, users.updateAgeGroup(account.userId(), 0, "50p"));
            assertEquals(0, users.updateAgeGroup(account.userId(), 1, null));
            assertThrows(DataIntegrityViolationException.class,
                    () -> db.update("UPDATE users SET status = 'UNKNOWN'"));
            assertEquals(1, db.update("UPDATE users SET status = 'SUSPENDED', auth_version = 1"));
        }
        try (var restarted = start(args)) {
            var users = restarted.getBean(UserMapper.class);
            var account = users.findByEmail("old@example.org").orElseThrow();
            assertEquals("기존 독자", account.nickname());
            assertEquals(UserMapper.Status.SUSPENDED, account.status());
            assertEquals(1, account.authVersion());
            assertEquals("50p", account.ageGroup());
            assertEquals(0, users.updateAgeGroup(account.userId(), 1, null));
            assertTrue(users.findActiveProfile(account.userId(), 1).isEmpty());
        }
    }

    @Test
    void rejectedCutsLeaveNoPartialToonAndAllowRetry() throws IOException {
        var detail = readExample("policy-briefing");
        var cuts = cutsFrom(detail);
        try (var context = start()) {
            long articleId = saveArticle(context.getBean(ArticleMapper.class), articleFrom(detail.get("source")));
            var toons = context.getBean(NewsToonRepository.class);
            var toon = new NewsToon(articleId, "제목", "요약", "POLICY", "한국어 4컷 재구성");
            var wrongCategory = new NewsToon(articleId, "제목", "요약", "GLOBAL", "한국어 4컷 재구성");
            assertThrows(IllegalArgumentException.class, () -> toons.save(wrongCategory, cuts));
            assertThrows(IllegalArgumentException.class, () -> toons.save(toon, cuts.subList(0, 3)));
            var wrongOrder = new NewsToonCut(4, cuts.getFirst().imageUrl(), "설명", "NARRATION", null, "자막", null);
            assertThrows(IllegalArgumentException.class,
                    () -> toons.save(toon, List.of(cuts.get(0), cuts.get(1), cuts.get(2), wrongOrder)));
            var otherVersion = new NewsToonCut(4, "/images/toons/102-v2/04.jpg", "설명", "NARRATION", null, "자막", null);
            assertThrows(IllegalArgumentException.class,
                    () -> toons.save(toon, List.of(cuts.get(0), cuts.get(1), cuts.get(2), otherVersion)));

            // 마지막 위치가 중복되면 먼저 넣은 세 컷과 뉴스툰도 모두 취소해야 한다.
            assertThrows(DuplicateKeyException.class,
                    () -> toons.save(toon, List.of(cuts.get(0), cuts.get(1), cuts.get(2), cuts.get(2))));
            assertTrue(toons.findIdByArticle(articleId).isEmpty());
            var noSpeaker = new NewsToonCut(4, cuts.getLast().imageUrl(), "설명", "SPEECH", null, "대사", null);
            assertThrows(DataIntegrityViolationException.class,
                    () -> toons.save(toon, List.of(cuts.get(0), cuts.get(1), cuts.get(2), noSpeaker)));
            assertTrue(toons.findIdByArticle(articleId).isEmpty());
            long toonId = toons.save(toon, cuts);
            assertEquals(cuts, toons.findCuts(toonId));
        }
    }

    @Test
    void captionAndNoteLimitsCountUnicodeCodePoints() throws IOException {
        var detail = readExample("global-voices");
        var cuts = new ArrayList<>(cutsFrom(detail));
        String url = cuts.getLast().imageUrl();
        try (var context = start()) {
            long id = saveArticle(context.getBean(ArticleMapper.class), articleFrom(detail.get("source")));
            var toons = context.getBean(NewsToonRepository.class);
            var toon = new NewsToon(id, "제목", "요약", "GLOBAL", "한국어 번역 및 4컷 재구성");
            cuts.set(3, new NewsToonCut(4, url, "설명", "NARRATION", null, "가".repeat(49), null));
            assertThrows(DataIntegrityViolationException.class, () -> toons.save(toon, cuts));
            cuts.set(3, new NewsToonCut(4, url, "설명", "NARRATION", null, "자막", "가".repeat(37)));
            assertThrows(DataIntegrityViolationException.class, () -> toons.save(toon, cuts));
            cuts.set(3, new NewsToonCut(4, url, "설명", "NARRATION", null,
                    "🎨".repeat(48), "🌏".repeat(36)));
            long toonId = toons.save(toon, cuts);
            assertEquals(cuts, toons.findCuts(toonId));
        }
    }

    @Test
    void comparesPolicyRevisionsNumericallyWithoutUpdatingThePublishedArticle() {
        try (var context = start()) {
            var eligibility = context.getBean(ArticleEligibility.class);
            var mapper = context.getBean(ArticleMapper.class);
            var original = policy("9");
            assertEquals(new NewArticle(original), eligibility.evaluate(original));
            long id = saveArticle(mapper, original);
            assertEquals(new Skipped(DUPLICATE), eligibility.evaluate(original));
            assertEquals(new Skipped(OUTDATED_REVISION), eligibility.evaluate(policy("8")));
            for (String revision : List.of("10", "1234567890123456789012345")) {
                Article incoming = policy(revision);
                assertEquals(new Correction(incoming, id, "9"), eligibility.evaluate(incoming));
            }
            assertEquals(original, mapper.findById(id).orElseThrow());
            for (String invalid : List.of("", "0", "-1", "10a", "1".repeat(101))) {
                assertEquals(new Skipped(INVALID_REVISION), eligibility.evaluate(policy(invalid)));
            }
        }
    }

    @Test
    void neverRegeneratesWhenStoredRevisionOrIncomingLicenseIsUnknown() {
        try (var context = start()) {
            var eligibility = context.getBean(ArticleEligibility.class);
            saveArticle(context.getBean(ArticleMapper.class), policy(null));
            assertEquals(new Skipped(INVALID_REVISION), eligibility.evaluate(policy("2")));
            assertEquals(new Skipped(UNVERIFIED_LICENSE), eligibility.evaluate(policy("2", null, null)));
            assertEquals(new Skipped(UNVERIFIED_LICENSE),
                    eligibility.evaluate(policy("2", "KOGL_1", "https://www.kogl.or.kr/info/licenseType3.do")));
        }
    }

    @Test
    void scopesDuplicatesToProviderAndKeyAndChecksReprintsBeforeLoadingPages() {
        try (var context = start()) {
            var eligibility = context.getBean(ArticleEligibility.class);
            String url = "https://globalvoices.org/2026/12/08/sample/";
            var article = new Article("GLOBAL_VOICES", "42", null, "EN", "City", "Original.",
                    "Global Voices", "Alex", LocalDate.of(2026, 12, 8), url,
                    "CC_BY", "https://creativecommons.org/licenses/by/3.0/");
            saveArticle(context.getBean(ArticleMapper.class), article);
            assertEquals(new Skipped(DUPLICATE), eligibility.evaluate(article));
            assertEquals(new NewArticle(policy("1")), eligibility.evaluate(policy("1")));
            var reprint = new Article("GLOBAL_VOICES", url, null, "EN", "City",
                    "An edited version is being republished on Global Voices under a content partnership agreement.",
                    "Global Voices", "Alex", article.publishedDate(), url, null, null);
            assertEquals(new Skipped(REPRINT), eligibility.evaluate(reprint));
        }
    }

    private static Article policy(String revision) {
        return policy(revision, "KOGL_1", "https://www.kogl.or.kr/info/licenseType1.do");
    }

    private static Article policy(String revision, String code, String license) {
        return new Article("POLICY_BRIEFING", "42", revision, "KO", "새 소식", "본문", "대한민국 정책브리핑",
                null, LocalDate.of(2026, 12, 8), "https://www.korea.kr/news/policyNewsView.do?newsId=42", code, license);
    }

    private static long saveArticle(ArticleMapper mapper, Article article) {
        assertEquals(1, mapper.insert(article));
        return mapper.findIdBySource(article.sourceProvider(), article.sourceArticleKey()).orElseThrow();
    }

    private static JsonNode readExample(String name) throws IOException {
        try (var input = DatabaseLifecycleTest.class.getResourceAsStream("/contracts/examples/" + name + ".json")) {
            return JSON.readTree(Objects.requireNonNull(input));
        }
    }

    private static Article articleFrom(JsonNode source) {
        boolean isGlobal = source.get("sourceProvider").asString().equals("GLOBAL_VOICES");
        String url = source.get("url").asString();
        return new Article(source.get("sourceProvider").asString(), isGlobal ? url : "148977599",
                isGlobal ? null : "1", source.get("language").asString(), source.get("title").asString(),
                "테스트 본문.\n".repeat(1000), source.get("publisher").asString(), source.get("author").stringValue(),
                LocalDate.parse(source.get("publishedDate").asString()), url, source.at("/license/code").asString(),
                source.at("/license/url").asString());
    }

    private static List<NewsToonCut> cutsFrom(JsonNode detail) {
        return detail.get("cuts").valueStream().map(cut -> new NewsToonCut(cut.get("cutOrder").asInt(),
                cut.get("imageUrl").asString(), cut.get("altText").asString(), cut.get("bubbleType").asString(),
                cut.get("speakerName").stringValue(), cut.get("captionText").asString(), cut.get("note").stringValue()
        )).toList();
    }
}
