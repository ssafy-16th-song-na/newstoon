package io.newstoon.collection.policy;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

// 외부 요청은 -Dtest=PolicyBriefingLiveIT 로 직접 선택한 경우에만 실행한다.
class PolicyBriefingLiveIT {
    @Test
    void matchesPublishedPolicyExample() {
        var client = new PolicyBriefingClient(System.getenv("NEWSTOON_POLICY_SERVICE_KEY"));
        var date = LocalDate.of(2026, 12, 9);
        var article = client.fetch(date).stream()
                .filter(item -> item.sourceArticleKey().equals("148977599"))
                .findFirst().orElseThrow();

        assertEquals(date, article.publishedDate());
        assertEquals("기후에너지환경부", article.publisher());
        assertTrue(article.title().contains("순환이용률"));
        assertTrue(article.body().contains("82.1%"));
        assertTrue(article.sourceRevision().matches("[1-9][0-9]*"));
        assertTrue(article.sourceUrl().contains("newsId=148977599"));
        assertEquals("KOGL_1", article.licenseCode());
    }
}
