package io.newstoon.persistence;

import java.time.LocalDate;

public record Article(
        String sourceProvider,
        String sourceArticleKey,
        String sourceRevision,
        String sourceLang,
        String title,
        String body,
        String publisher,
        String author,
        LocalDate publishedDate,
        String sourceUrl,
        String licenseCode,
        String licenseUrl
) { }
