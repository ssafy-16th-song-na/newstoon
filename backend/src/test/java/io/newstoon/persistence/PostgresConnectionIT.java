package io.newstoon.persistence;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.StandardEnvironment;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

// 기본 테스트에서는 실행하지 않는다. 원격 DB에서는 연결 정보만 조회한다.
class PostgresConnectionIT {
    @Import(DataSourceAutoConfiguration.class)
    static class ConnectionOnly { }

    @Test
    void verifyReadOnlyConnection() throws Exception {
        var host = System.getenv("NEWSTOON_PG_HOST");
        assertTrue(host != null && host.matches("[a-zA-Z0-9.-]+"), "NEWSTOON_PG_HOST에 호스트만 지정하세요.");
        var cert = System.getenv("NEWSTOON_PG_SSL_CERT");
        assertTrue(cert != null && !cert.isBlank(), "NEWSTOON_PG_SSL_CERT에 인증서 경로를 지정하세요.");
        var directory = System.getenv().getOrDefault("NEWSTOON_PG_SECRET_DIR",
                Path.of(System.getProperty("user.home"), ".newstoon").toString());

        // 개인 설정이나 다른 데이터 소스가 검사 대상을 바꾸지 못하게 한다.
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        try (var app = new SpringApplicationBuilder(ConnectionOnly.class).environment(env)
                .web(WebApplicationType.NONE).bannerMode(Banner.Mode.OFF)
                .run("--spring.config.location=classpath:/", "--spring.profiles.active=postgres,pg-check",
                        "--NEWSTOON_PG_HOST=" + host, "--NEWSTOON_PG_SSL_CERT=" + Path.of(cert).toAbsolutePath(),
                        "--NEWSTOON_PG_SECRET_DIR=" + Path.of(directory).toAbsolutePath().toString().replace('\\', '/'))) {
            var pool = app.getBean(HikariDataSource.class);
            assertTrue(pool.getJdbcUrl().startsWith("jdbc:postgresql://" + host + ":8080/newstoon?"));
            assertTrue(pool.isReadOnly());
            assertEquals("verify-full", pool.getDataSourceProperties().getProperty("sslmode"));
            assertEquals("require", pool.getDataSourceProperties().getProperty("channelBinding"));
            assertEquals("scram-sha-256", pool.getDataSourceProperties().getProperty("requireAuth"));
            assertEquals("never", env.getProperty("spring.sql.init.mode"));
            assertEquals("never", env.getProperty("spring.batch.jdbc.initialize-schema"));
            try (var db = pool.getConnection();
                 var statement = db.createStatement();
                 var row = statement.executeQuery("""
                         SELECT 1, current_database(), current_user, current_setting('transaction_read_only'), ssl
                         FROM pg_stat_ssl WHERE pid = pg_backend_pid()
                         """)) {
                assertTrue(row.next());
                assertEquals(1, row.getInt(1));
                assertEquals("newstoon", row.getString(2));
                assertEquals("newstoon", row.getString(3));
                assertEquals("on", row.getString(4));
                assertTrue(row.getBoolean(5));
            }
        }
    }
}
