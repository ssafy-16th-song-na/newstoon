package io.newstoon.seed;

import io.newstoon.NewsToonApplication;
import io.newstoon.persistence.ArticleMapper;
import io.newstoon.persistence.NewsToonRepository;
import io.newstoon.rag.EvidenceImporter;
import io.newstoon.rag.EvidenceStore;
import io.newstoon.rag.EvidenceStore.Changes;
import io.newstoon.rag.PassageIndex;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static io.newstoon.seed.SeedExample.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

abstract class EvidenceFixture {
    @TempDir Path temp;
    ConfigurableApplicationContext app;
    JdbcTemplate db;
    EvidenceStore store;
    private EvidenceImporter importer;
    PassageIndex index;
    ObjectNode data;
    long policyId;
    long policyToon;
    long globalToon;

    @BeforeEach
    void start() throws IOException {
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        app = new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).web(WebApplicationType.NONE).bannerMode(Banner.Mode.OFF)
                .properties("logging.level.root=WARN", "spring.config.location=classpath:/,classpath:/config/")
                .run("--NEWSTOON_UPLOAD_ROOT=" + temp.resolve("uploads"));
        db = app.getBean(JdbcTemplate.class);
        store = app.getBean(EvidenceStore.class);
        importer = app.getBean(EvidenceImporter.class);
        index = app.getBean(PassageIndex.class);
        data = resource("/contracts/rag/evidence.json");
        var seed = temp.resolve("seed");
        // 기사 ID와 뉴스툰 ID가 우연히 같아서 잘못된 조인이 통과하지 않도록 한다.
        db.execute("ALTER TABLE newstoon ALTER COLUMN toon_id RESTART WITH 501");
        forEvidence(seed);
        var report = app.getBean(SeedImporter.class).run(seed);
        assertEquals(2, report.count(SeedImporter.Status.IMPORTED), report.entries()::toString);
        var articles = app.getBean(ArticleMapper.class);
        var toons = app.getBean(NewsToonRepository.class);
        policyId = articles.findIdBySource("POLICY_BRIEFING", "148977599").orElseThrow();
        policyToon = toons.findIdByArticle(policyId).orElseThrow();
        long globalId = articles.findIdBySource("GLOBAL_VOICES", "https://globalvoices.org/?p=861534").orElseThrow();
        globalToon = toons.findIdByArticle(globalId).orElseThrow();
    }

    @AfterEach
    void close() {
        if (app != null) app.close();
    }

    Changes runImport() throws IOException {
        var file = temp.resolve("evidence.json");
        Files.write(file, JSON.writeValueAsBytes(data));
        return importer.run(file);
    }

    ObjectNode node(String path) {
        return (ObjectNode) data.at(path);
    }
}
