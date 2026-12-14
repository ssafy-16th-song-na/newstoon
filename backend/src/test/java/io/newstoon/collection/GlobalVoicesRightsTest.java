package io.newstoon.collection;

import io.newstoon.persistence.Article;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.time.LocalDate;

import static io.newstoon.collection.ArticleDecision.*;
import static io.newstoon.collection.ArticleDecision.SkipReason.*;
import static org.junit.jupiter.api.Assertions.*;

class GlobalVoicesRightsTest {
    private static final String URL = "https://globalvoices.org/2026/12/08/sample/";
    private static final String LICENSE = "https://creativecommons.org/licenses/by/3.0/";
    private static final String BODY = "The city announced a partnership between schools.";
    private static final String PAGE = """
            <html><head>
                <link rel="canonical" href="%s">
                <meta property="og:title" content="City news">
            </head><body>
                <div class="full-article"><div class="entry-container"><div class="entry">
                    <figure>Image under CC BY-SA</figure><p>%s</p>
                </div></div></div>
                <div class="postfooter-credits">
                    <div class="license"><a rel="license" href="%s">CC BY</a></div>
                    <div class="contributor-name"><span class="credit-label">Written by</span>
                        <a class="user-link">Alex</a></div>
                </div>
                <footer><a rel="license" href="%s">Site license</a></footer>
            </body></html>
            """.formatted(URL, BODY, LICENSE, LICENSE);

    @Test
    void confirmsArticleSpecificCreditsAndLicenseWithoutChangingInput() {
        var raw = article(URL, BODY, null, null);
        var result = assertInstanceOf(NewArticle.class, verify(PAGE, raw));
        assertEquals(article(URL, BODY, "CC_BY", LICENSE), result.article());
        assertNull(raw.licenseCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"postfooter-credits", "Alex", "Written by", "City news", "entry-container",
            "canonical", "schools", "https://creativecommons.org/licenses/by/3.0/"})
    void refusesMissingOrMismatchedEvidenceEvenIfSiteFooterIsLicensed(String marker) {
        String page = PAGE.replaceFirst(java.util.regex.Pattern.quote(marker), "different");
        assertEquals(new Skipped(UNVERIFIED_LICENSE), verify(page, article(URL, BODY, null, null)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Originally published by another outlet.", "This story first appeared elsewhere.",
            "REPRINTED with permission.", "Republished under a content partnership agreement."})
    void checksTheOriginalForNoticesOmittedFromTheFeed(String notice) {
        assertEquals(new Skipped(REPRINT), verify(PAGE.replace(BODY, notice), article(URL, BODY, null, null)));
    }

    @Test
    void rejectsConflictingInlineLicenseEvenWhenLinkTextDoesNotNameTheLicense() {
        String notice = "<a rel='license' href='https://creativecommons.org/licenses/by-nd/3.0/'>Terms</a>";
        assertEquals(new Skipped(UNVERIFIED_LICENSE),
                verify(PAGE.replace(BODY, notice), article(URL, "Terms", null, null)));
    }

    @Test
    void neverOverridesContradictoryTerms() {
        String restricted = "All rights reserved.";
        assertEquals(new Skipped(UNVERIFIED_LICENSE),
                verify(PAGE.replace(BODY, restricted), article(URL, restricted, null, null)));
        assertEquals(new Skipped(UNVERIFIED_LICENSE),
                verify(PAGE, article(URL, BODY, "CC_BY_ND", "https://creativecommons.org/licenses/by-nd/3.0/")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://globalvoices.org.example/2026/12/08/sample/",
            "https://guest@globalvoices.org/2026/12/08/sample/", "https://globalvoices.org/feed/",
            "http://globalvoices.org/2026/12/08/sample/"})
    void doesNotFetchUntrustedLinks(String url) {
        var rights = new GlobalVoicesRights(link -> fail("원문을 요청하면 안 됩니다."));
        assertEquals(new Skipped(INVALID_SOURCE), rights.verify(article(url, BODY, null, null)));
    }

    @Test
    void skipsWhenTheArticleIsNotAvailable() {
        var rights = new GlobalVoicesRights(link -> { throw new IOException("unavailable"); });
        assertEquals(new Skipped(SOURCE_UNAVAILABLE), rights.verify(article(URL, BODY, null, null)));
    }

    private static ArticleDecision verify(String html, Article article) {
        return new GlobalVoicesRights(url -> Jsoup.parse(html)).verify(article);
    }

    private static Article article(String url, String body, String code, String license) {
        return new Article("GLOBAL_VOICES", url, null, "EN", "City news", body, "Global Voices", "Alex",
                LocalDate.of(2026, 12, 8), url, code, license);
    }
}
