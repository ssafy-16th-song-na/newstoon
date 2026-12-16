package io.newstoon.collection;

import io.newstoon.persistence.Article;
import io.newstoon.persistence.ArticleMapper;
import org.jsoup.Jsoup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigInteger;

import static io.newstoon.collection.ArticleDecision.*;
import static io.newstoon.collection.ArticleDecision.SkipReason.*;

@Service
public class ArticleEligibility {
    private static final Logger log = LoggerFactory.getLogger(ArticleEligibility.class);
    private final ArticleMapper articles;
    private final GlobalVoicesRights rights;

    ArticleEligibility(ArticleMapper articles, GlobalVoicesRights rights) {
        this.articles = articles;
        this.rights = rights;
    }

    public ArticleDecision evaluate(Article article) {
        ArticleDecision decision = decide(article, null);
        if (decision instanceof Skipped skipped) {
            log.info("기사 생성 제외 provider={} key={} reason={}", logValue(article.sourceProvider()),
                    logValue(article.sourceArticleKey()), skipped.reason());
        }
        return decision;
    }

    /** 등록 명령은 저장된 원문으로만 이용 조건을 대조한다. 누락 시 네트워크로 대체하지 않는다. */
    public ArticleDecision evaluatePrepared(Article article, String rightsHtml) {
        if ("GLOBAL_VOICES".equals(article.sourceProvider())) {
            if (article.sourceRevision() != null) {
                return new Skipped(INVALID_REVISION);
            }
            if (blank(rightsHtml) || blank(article.licenseCode()) || blank(article.licenseUrl())) {
                return new Skipped(UNVERIFIED_LICENSE);
            }
        }
        return decide(article, new GlobalVoicesRights(ignored -> Jsoup.parse(rightsHtml)));
    }

    private ArticleDecision decide(Article a, GlobalVoicesRights offline) {
        if (blank(a.sourceArticleKey()) || blank(a.title()) || blank(a.body()) || blank(a.publisher())
                || blank(a.sourceUrl()) || a.publishedDate() == null) {
            return new Skipped(INVALID_SOURCE);
        }
        if ("POLICY_BRIEFING".equals(a.sourceProvider())) {
            return policy(a);
        }
        if ("GLOBAL_VOICES".equals(a.sourceProvider())) {
            return globalVoices(a, offline);
        }
        return new Skipped(INVALID_SOURCE);
    }

    private ArticleDecision policy(Article a) {
        String url = "https://www.korea.kr/news/policyNewsView.do?newsId=" + a.sourceArticleKey();
        if (!"KO".equals(a.sourceLang()) || !a.sourceArticleKey().matches("[0-9]+")
                || !(a.sourceUrl().equals(url) || a.sourceUrl().startsWith(url + "&"))) {
            return new Skipped(INVALID_SOURCE);
        }
        if (!"KOGL_1".equals(a.licenseCode()) || !"https://www.kogl.or.kr/info/licenseType1.do".equals(a.licenseUrl())) {
            return new Skipped(UNVERIFIED_LICENSE);
        }
        if (!validRevision(a.sourceRevision())) {
            return new Skipped(INVALID_REVISION);
        }
        var stored = articles.findSource(a.sourceProvider(), a.sourceArticleKey());
        if (stored.isEmpty()) {
            return new NewArticle(a);
        }

        var previous = stored.get();
        if (!validRevision(previous.sourceRevision())) {
            return new Skipped(INVALID_REVISION);
        }
        int change = new BigInteger(a.sourceRevision()).compareTo(new BigInteger(previous.sourceRevision()));
        if (change <= 0) {
            return new Skipped(change == 0 ? DUPLICATE : OUTDATED_REVISION);
        }
        return new Correction(a, previous.articleId(), previous.sourceRevision());
    }

    private ArticleDecision globalVoices(Article a, GlobalVoicesRights offline) {
        if (!"EN".equals(a.sourceLang()) || !"Global Voices".equals(a.publisher()) || blank(a.author())
                || !GlobalVoicesRights.isArticleUrl(a.sourceUrl())) {
            return new Skipped(INVALID_SOURCE);
        }
        if (GlobalVoicesRights.isReprint(a.body())) {
            return new Skipped(REPRINT);
        }
        if (offline != null && offline.verify(a) instanceof Skipped skipped) {
            return skipped;
        }
        // 이미 저장된 RSS 항목은 원문을 다시 요청하지 않는다.
        if (articles.findSource(a.sourceProvider(), a.sourceArticleKey()).isPresent()) {
            return new Skipped(DUPLICATE);
        }
        return offline == null ? rights.verify(a) : new NewArticle(a);
    }

    private static String logValue(String value) {
        if (blank(value)) {
            return "unknown";
        }
        return value.substring(0, Math.min(value.length(), 160)).replaceAll("\\p{Cntrl}", "_");
    }

    private static boolean validRevision(String value) {
        return value != null && value.matches("[1-9][0-9]{0,99}");
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
