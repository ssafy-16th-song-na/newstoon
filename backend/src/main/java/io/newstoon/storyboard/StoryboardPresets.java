package io.newstoon.storyboard;

import io.newstoon.collection.ArticleDecision;
import io.newstoon.persistence.Article;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

import static io.newstoon.storyboard.StoryboardDocument.*;
import static io.newstoon.storyboard.StoryboardException.Reason.*;

record StoryboardPresets(List<Style> styles, List<CharacterPreset> characters) {
    Request request(ArticleDecision decision, String styleKey, List<String> characterIds) {
        Article article = switch (decision) {
            case ArticleDecision.NewArticle item -> item.article();
            case ArticleDecision.Correction item -> item.article();
            case ArticleDecision.Skipped ignored -> throw new StoryboardException(NOT_ELIGIBLE, "제외된 기사입니다.");
        };
        if (article.body() == null || article.body().isBlank() || article.publishedDate() == null
                || characterIds == null || characterIds.isEmpty() || new HashSet<>(characterIds).size() != characterIds.size()) {
            throw new StoryboardException(INVALID_REQUEST, "본문, 발행일과 중복 없는 등장인물 목록이 필요합니다.");
        }
        Style style = styles.stream().filter(s -> s.styleKey().equals(styleKey)).findFirst()
                .orElseThrow(() -> new StoryboardException(INVALID_REQUEST, "등록되지 않은 화풍입니다."));
        List<CharacterPreset> cast = characterIds.stream().map(this::character).toList();
        return new Request(source(article), style, cast);
    }

    static Source source(Article article) {
        return new Source(article.sourceProvider(), article.sourceArticleKey(), article.sourceRevision(),
                article.title(), article.publisher(), article.author(), article.sourceUrl(), article.publishedDate().toString(),
                article.sourceLang(), new License(article.licenseCode(), article.licenseUrl()), evidence(article));
    }

    private CharacterPreset character(String id) {
        return characters.stream().filter(c -> c.characterId().equals(id)).findFirst()
                .orElseThrow(() -> new StoryboardException(INVALID_REQUEST, "등록되지 않은 캐릭터입니다."));
    }

    private static List<Evidence> evidence(Article article) {
        var paragraphs = article.body().lines().map(String::strip).filter(line -> !line.isEmpty()).toList();
        var facts = new ArrayList<Evidence>();
        if (paragraphs.size() > 1) {
            for (String text : paragraphs) {
                facts.add(new Evidence("F" + (facts.size() + 1), text));
            }
        } else {
            // HTML 수집기가 한 줄로 합친 본문은 문장 경계로 나눈다. 숫자의 소수점은 유지한다.
            var locale = "EN".equals(article.sourceLang()) ? Locale.ENGLISH : Locale.KOREAN;
            var sentences = BreakIterator.getSentenceInstance(locale);
            String text = paragraphs.getFirst();
            sentences.setText(text);
            int start = sentences.first();
            for (int end = sentences.next(); end != BreakIterator.DONE; start = end, end = sentences.next()) {
                facts.add(new Evidence("F" + (facts.size() + 1), text.substring(start, end).strip()));
            }
        }
        return List.copyOf(facts);
    }
}
