package io.newstoon.collection.globalvoices;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GlobalVoicesLiveIT {
    @Test
    void fetchesAnEnglishArticleFromTheCurrentFeed() {
        var articles = new GlobalVoicesFeedClient().fetch();
        assertFalse(articles.isEmpty());
        var article = articles.getFirst();
        assertEquals("GLOBAL_VOICES", article.sourceProvider());
        assertEquals("EN", article.sourceLang());
        assertFalse(article.title().isBlank());
        assertFalse(article.body().isBlank());
        assertFalse(article.author().isBlank());
        assertNotNull(article.publishedDate());
        assertFalse(article.sourceArticleKey().isBlank());
        assertTrue(article.sourceUrl().startsWith("https://globalvoices.org/"));
        System.out.printf("Global Voices %d건 | %s | %s | %s | %s | 본문 %d자 | %s%n",
                articles.size(), article.sourceArticleKey(), article.title(), article.author(),
                article.publishedDate(), article.body().length(), article.sourceUrl());
    }
}
