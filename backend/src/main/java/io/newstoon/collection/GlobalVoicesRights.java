package io.newstoon.collection;

import io.newstoon.persistence.Article;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static io.newstoon.collection.ArticleDecision.*;
import static io.newstoon.collection.ArticleDecision.SkipReason.*;

@Component
final class GlobalVoicesRights {
    private static final String CC_BY = "https://creativecommons.org/licenses/by/3.0/";
    private static final Pattern ARTICLE_URL = Pattern.compile(
            "https://globalvoices\\.org/[0-9]{4}/[0-9]{2}/[0-9]{2}/[A-Za-z0-9_%-]+/");
    private static final Pattern REPRINT_NOTICE = Pattern.compile(
            "(?i)\\b(content partnership agreement|re-?published|reprinted|reproduced (here|with permission|from)"
                    + "|(first|originally) (published|appeared|posted|written))\\b");
    private static final Pattern RESTRICTION = Pattern.compile(
            "(?i)\\b(all rights reserved|no derivatives|non-?commercial use only|CC BY[- ](NC|ND|SA))\\b");

    @FunctionalInterface
    interface PageLoader {
        Document load(String url) throws IOException;
    }

    private final PageLoader pages;

    GlobalVoicesRights() {
        this(url -> {
            var response = Jsoup.connect(url).followRedirects(false).timeout(10_000).maxBodySize(2_000_000).execute();
            if (response.statusCode() != 200) {
                throw new IOException("Global Voices 원문을 확인할 수 없습니다.");
            }
            return response.parse();
        });
    }

    GlobalVoicesRights(PageLoader pages) {
        this.pages = pages;
    }

    static boolean isArticleUrl(String url) {
        return ARTICLE_URL.matcher(url).matches();
    }

    static boolean isReprint(String text) {
        return REPRINT_NOTICE.matcher(text).find();
    }

    ArticleDecision verify(Article a) {
        if (!isArticleUrl(a.sourceUrl())) {
            return new Skipped(INVALID_SOURCE);
        }
        if ((a.licenseCode() != null || a.licenseUrl() != null)
                && !("CC_BY".equals(a.licenseCode()) && CC_BY.equals(a.licenseUrl()))) {
            return new Skipped(UNVERIFIED_LICENSE);
        }
        Document page;
        try {
            page = pages.load(a.sourceUrl());
        } catch (IOException e) {
            return new Skipped(SOURCE_UNAVAILABLE);
        }

        // 사이트 공통 푸터의 라이선스는 전재물에도 표시된다. 해당 기사의 크레딧과 본문을 대조한다.
        var entries = page.select(".full-article .entry-container > .entry");
        var credits = page.select(".postfooter-credits");
        if (entries.size() != 1 || credits.size() != 1
                || !a.sourceUrl().equals(page.select("head link[rel=canonical]").attr("href"))
                || !a.title().equals(page.select("head meta[property=og:title]").attr("content"))) {
            return new Skipped(UNVERIFIED_LICENSE);
        }
        Element entry = entries.first();
        entry.select(".wp-caption, .wp-caption-text, figure, figcaption, img, video, audio, iframe, script, style, noscript")
                .remove();
        String body = entry.text();
        if (isReprint(body)) {
            return new Skipped(REPRINT);
        }
        if (entry.select("a[rel=license], a[href*='creativecommons.org/licenses/']").stream()
                .anyMatch(link -> !CC_BY.equals(link.attr("href")))) {
            return new Skipped(UNVERIFIED_LICENSE);
        }
        var licenses = credits.select(".license a[rel=license]");
        String authors = credits.select(".contributor-name").stream()
                .filter(name -> "Written by".equals(name.select(".credit-label").text()))
                .map(name -> name.select("a.user-link").text()).collect(Collectors.joining(", "));
        if (licenses.size() != 1 || !CC_BY.equals(licenses.attr("href")) || !a.author().equals(authors)
                || !a.body().equals(body) || RESTRICTION.matcher(body).find()) {
            return new Skipped(UNVERIFIED_LICENSE);
        }
        return new NewArticle(new Article(a.sourceProvider(), a.sourceArticleKey(), null, a.sourceLang(),
                a.title(), body, a.publisher(), authors, a.publishedDate(), a.sourceUrl(), "CC_BY", CC_BY));
    }
}
