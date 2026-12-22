package io.newstoon.seed;

import io.newstoon.NewsToonApplication;
import io.newstoon.feed.TeamSeed;
import org.springframework.context.ApplicationContext;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;

import static java.nio.charset.StandardCharsets.UTF_8;

/** 시연 전용 작업 폴더에서만 실행한다. 서비스 JAR와 HTTP API에는 포함하지 않는다. */
public final class DemoSetup {
    private DemoSetup() { }

    public static void main(String[] args) throws Exception {
        Path root = Path.of("").toRealPath();
        boolean team = args.length == 2;
        if ((!team && args.length != 10) || !root.endsWith(Path.of("data", "newstoon-demo"))
                || !Files.readString(root.resolve(".owner")).equals("newstoon-demo-v1")) {
            throw new IllegalStateException("저장소의 node demo.mjs setup 명령으로 실행하세요.");
        }
        var app = new SpringApplication(NewsToonApplication.class);
        app.setWebApplicationType(WebApplicationType.NONE);
        try (var context = app.run("--spring.profiles.active=local", "--spring.config.location=classpath:/application.yml",
                "--spring.datasource.url=jdbc:h2:file:./db/news;WRITE_DELAY=0",
                "--NEWSTOON_UPLOAD_ROOT=./uploads", "--NEWSTOON_GMS_ENABLED=false",
                "--NEWSTOON_VARIANT_LOCAL_PORT=0", "--spring.batch.job.enabled=false")) {
            var db = context.getBean(JdbcTemplate.class);
            if (team) {
                TeamSeed.importDemo(context, Path.of(args[0]), Path.of(args[1]));
                count(db, "article", 11);
                count(db, "newstoon", 11);
                count(db, "newstoon_cut", 44);
                count(db, "newstoon_variant", 21);
            } else {
                originals(context, db, args);
            }
            new TransactionTemplate(context.getBean(PlatformTransactionManager.class)).executeWithoutResult(tx -> {
                account(db, "reader@example.org", "시연 독자", "USER", "DEMO_READER_PASSWORD");
                account(db, "admin@example.org", "시연 관리자", "ADMIN", "DEMO_ADMIN_PASSWORD");
                DemoCommunity.install(db);
            });
        }
    }

    private static void originals(ApplicationContext context, JdbcTemplate db, String[] args) throws Exception {
        var report = context.getBean(SeedImporter.class).run(Path.of(args[0]));
        System.out.println(report.summary());
        if (report.failed() || report.entries().size() != 20 || report.documents() == null) {
            report.entries().stream().filter(e -> e.status() == SeedImporter.Status.FAILED)
                    .forEach(System.err::println);
            throw new IllegalStateException("원본과 근거 자료를 확인하세요.");
        }
        var importer = context.getBean(VariantImporter.class);
        var ids = new HashSet<String>();
        for (int i = 1; i < args.length; i++) ids.add(importer.run(Path.of(args[i])));
        if (ids.size() != 9) throw new IllegalStateException("화풍 세트가 중복됩니다.");

        count(db, "article", 20);
        count(db, "newstoon", 20);
        count(db, "newstoon_cut", 80);
        count(db, "article_document", 40);
        count(db, "article_passage", 61);
        count(db, "newstoon_variant", 9);
    }

    private static void count(JdbcTemplate db, String table, int expected) {
        int actual = db.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        if (actual != expected) throw new IllegalStateException(table + " 기대 " + expected + "건, 실제 " + actual + "건");
        System.out.println(table + " " + actual);
    }

    private static void account(JdbcTemplate db, String email, String nickname, String role, String variable) {
        var existing = db.queryForList("SELECT role, status FROM users WHERE email = ?", email);
        if (existing.isEmpty()) {
            db.update("INSERT INTO users (email, password_hash, nickname, role) VALUES (?, ?, ?, ?)",
                    email, passwordHash(email, variable), nickname, role);
        } else if (!role.equals(existing.getFirst().get("role")) || !"ACTIVE".equals(existing.getFirst().get("status"))) {
            throw new IllegalStateException(email + " 권한이나 상태가 달라 변경하지 않았습니다. 계정을 확인하세요.");
        }
        System.out.println(role + " " + email);
    }

    private static String passwordHash(String email, String variable) {
        var password = System.getenv(variable);
        if (password == null && System.console() != null) {
            char[] input = System.console().readPassword("%s password: ", email);
            if (input != null) {
                password = new String(input);
                Arrays.fill(input, '\0');
            }
        }
        var trimmed = password == null ? "" : password.strip();
        if (trimmed.codePointCount(0, trimmed.length()) < 8 || password.getBytes(UTF_8).length > 72
                || password.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(variable + " 또는 콘솔에 시연 암호를 입력하세요. 8자 이상, UTF-8 최대 72바이트");
        }
        return new BCryptPasswordEncoder().encode(password);
    }
}
