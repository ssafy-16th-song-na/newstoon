package io.newstoon.collection;

import io.newstoon.persistence.ArticleMapper;
import org.jsoup.Jsoup;

import java.util.function.Function;

public final class BatchTestSources {
    private BatchTestSources() { }

    public static ArticleEligibility offline(ArticleMapper articles, Function<String, String> page) {
        return new ArticleEligibility(articles, new GlobalVoicesRights(url -> Jsoup.parse(page.apply(url))));
    }
}
