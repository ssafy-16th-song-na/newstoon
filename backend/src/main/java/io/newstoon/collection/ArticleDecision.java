package io.newstoon.collection;

import io.newstoon.persistence.Article;

public sealed interface ArticleDecision {
    record NewArticle(Article article) implements ArticleDecision { }

    // 새 대본과 컷이 준비된 후에만 기존 공개본을 교체할 수 있도록 비교 기준을 넘긴다.
    record Correction(Article article, long articleId, String previousRevision) implements ArticleDecision { }

    record Skipped(SkipReason reason) implements ArticleDecision { }

    enum SkipReason {
        INVALID_SOURCE, INVALID_REVISION, UNVERIFIED_LICENSE, REPRINT, SOURCE_UNAVAILABLE,
        DUPLICATE, OUTDATED_REVISION
    }
}
