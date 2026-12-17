package io.newstoon.ai;

import io.newstoon.ai.AiUsage.*;
import io.newstoon.ai.GenerationPolicy.Mode;
import io.newstoon.ai.GenerationPolicy.Source;
import io.newstoon.persistence.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.stream.IntStream;

import static io.newstoon.ai.GenerationTestSupport.testApplication;
import static org.junit.jupiter.api.Assertions.*;

class GmsRunRecoveryTest {
    @Test
    void pendingImageSurvivesRollbackAndFileRestartWithoutChangingThePublishedToon(@TempDir Path dir) throws SQLException {
        String[] args = {"--spring.profiles.active=local", "--NEWSTOON_DB_PATH=" + dir.resolve("news")};
        var original = new Generation(Generation.create().requestId(), 81L);
        var article = new Article("POLICY_BRIEFING", "42", "1", "KO", "기사", "본문", "기관", null,
                LocalDate.of(2026, 12, 9), "https://example.org/news/42", "KOGL_1", "https://example.org/license");
        var cuts = IntStream.rangeClosed(1, 4).mapToObj(i -> new NewsToonCut(i,
                "/images/toons/original/0" + i + ".jpg", "설명", "NARRATION", null, "자막", null)).toList();
        var image = new Call(AiSettings.Purpose.IMAGE, "mock-image", 1, "1024x1536", "low");
        ArticleRef correction;
        NewsToon published;
        long toonId;
        try (var first = testApplication(args)) {
            var articles = first.getBean(ArticleMapper.class);
            articles.insert(article);
            long id = articles.findIdBySource(article.sourceProvider(), article.sourceArticleKey()).orElseThrow();
            published = new NewsToon(id, "제목", "요약", "POLICY", "재구성");
            toonId = first.getBean(NewsToonRepository.class).save(published, cuts);
            correction = new ArticleRef(article.sourceProvider(), article.sourceArticleKey(), "2", id);
            var usage = first.getBean(AiUsage.class);
            new TransactionTemplate(first.getBean(PlatformTransactionManager.class)).executeWithoutResult(tx -> {
                var text = Attempt.create(original, correction, Call.storyboard("mock-news"));
                assertTrue(usage.begin(text, Mode.GMS, Source.GMS, false));
                usage.finish(text, Outcome.SUCCESS, Reading.unknown());
                assertTrue(usage.begin(Attempt.create(original, correction, image), Mode.GMS, Source.GMS, false));
                // 결과를 확정하기 전에 프로세스가 중단된 상태를 재현한다.
                tx.setRollbackOnly();
            });
            // 이 테스트의 임시 파일만 정상 종료 절차를 생략해 닫는다.
            var url = "jdbc:h2:file:" + dir.resolve("news") + ";IFEXISTS=TRUE";
            try (var connection = DriverManager.getConnection(url, "sa", "");
                 var statement = connection.createStatement()) {
                statement.execute("SHUTDOWN IMMEDIATELY");
            }
        }

        try (var restarted = testApplication(args)) {
            var guard = restarted.getBean(GmsRunGuard.class);
            var usage = restarted.getBean(AiUsage.class);
            var retry = new Generation(original.requestId(), 82L);
            assertEquals(GmsRunGuard.Decision.REVIEW_REQUIRED, guard.check(original, correction, image));
            assertEquals(GmsRunGuard.Decision.REVIEW_REQUIRED, guard.check(retry, correction, image));
            assertFalse(usage.begin(Attempt.create(original, correction, image), Mode.GMS, Source.GMS, false));
            assertFalse(usage.begin(Attempt.create(retry, correction, image), Mode.GMS, Source.GMS, false));
            var steps = guard.steps(original);
            assertEquals(2, steps.size());
            assertEquals(Outcome.SUCCESS, steps.getFirst().outcome());
            assertEquals(Outcome.PENDING, steps.getLast().outcome());
            var toons = restarted.getBean(NewsToonRepository.class);
            assertEquals(published, toons.findById(toonId).orElseThrow());
            assertEquals(cuts, toons.findCuts(toonId));
        }
    }
}
