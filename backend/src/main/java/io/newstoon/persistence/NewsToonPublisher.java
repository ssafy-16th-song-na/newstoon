package io.newstoon.persistence;

import io.newstoon.ai.AiUsage;
import io.newstoon.ai.AiUsageMapper;
import io.newstoon.ai.GenerationPolicy.Source;
import io.newstoon.collection.ArticleDecision;
import io.newstoon.image.PanelStore;
import io.newstoon.storyboard.StoryboardDocument;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigInteger;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import static io.newstoon.collection.ArticleDecision.*;
import static io.newstoon.storyboard.StoryboardDocument.CharacterPreset;

/** 사전 등록과 생성 배치가 공유하는 기사 한 건의 공개 처리. */
@Service
public class NewsToonPublisher {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final ArticleMapper articles;
    private final NewsToonRepository toons;
    private final PanelStore store;
    private final AiUsageMapper usage;

    NewsToonPublisher(ArticleMapper articles, NewsToonRepository toons, PanelStore store, AiUsageMapper usage) {
        this.usage = usage;
        this.articles = articles;
        this.toons = toons;
        this.store = store;
    }

    @Transactional
    public long publishPrepared(ArticleDecision decision, StoryboardDocument document, String category,
                                List<byte[]> images) {
        return publish(decision, document, category, Source.PREGENERATED, store.storePrepared(images));
    }

    @Transactional
    public long publish(ArticleDecision decision, StoryboardDocument document, String category,
                        Source origin, PanelStore.Stored images) {
        return publish(decision, document, category, origin, images, null);
    }

    /** 게시본과 사용량의 기사 연결을 함께 커밋한다. 실패하면 이전 공개본만 남는다. */
    @Transactional
    public long publishBatch(ArticleDecision decision, StoryboardDocument document, String category,
                             PanelStore.Stored images, AiUsage.Generation generation) {
        Objects.requireNonNull(generation.batchExecutionId());
        if (toons.hasPublishedImages(images.generationId())) {
            throw new IllegalArgumentException("이미 공개한 이미지 묶음입니다.");
        }
        store.preparePublication(images);
        return publish(decision, document, category, Source.GMS, images, generation);
    }

    private long publish(ArticleDecision decision, StoryboardDocument document, String category,
                         Source origin, PanelStore.Stored images, AiUsage.Generation generation) {
        Objects.requireNonNull(origin);
        Article article = switch (decision) {
            case NewArticle item -> item.article();
            case Correction item -> item.article();
            case Skipped ignored -> throw new IllegalArgumentException("제외된 기사입니다.");
        };
        var request = document.request();
        var source = request.article();
        boolean global = "GLOBAL_VOICES".equals(article.sourceProvider());
        if (images.imageUrls().size() != 4 || global != "GLOBAL".equals(category)
                || !article.sourceProvider().equals(source.sourceProvider())
                || !article.sourceArticleKey().equals(source.articleId())
                || !Objects.equals(article.sourceRevision(), source.sourceRevision())) {
            throw new IllegalArgumentException("원문·카테고리·이미지 묶음을 확인하세요.");
        }
        long id = saveArticle(decision, article);
        if (generation != null) {
            usage.linkArticle(generation.requestId(), id);
        }
        var cast = request.characters().stream()
                .collect(Collectors.toMap(CharacterPreset::characterId, CharacterPreset::displayName));
        var board = document.storyboard();
        var cuts = board.cuts().stream().map(c -> {
            var overlay = c.overlay();
            var name = overlay.speakerId() == null ? null : cast.get(overlay.speakerId());
            return new NewsToonCut(c.cutOrder(), images.imageUrls().get(c.cutOrder() - 1), c.action(),
                    overlay.bubbleType(), name, overlay.captionText(), overlay.note());
        }).toList();
        String summary = cuts.stream().map(NewsToonCut::captionText).collect(Collectors.joining(" "));
        String adaptation = global ? "한국어 번역 및 4컷 재구성" : "한국어 4컷 재구성";
        var toon = new NewsToon(id, board.headline(), summary, category, adaptation, origin,
                JSON.writeValueAsString(document), generation == null ? null : generation.batchExecutionId());
        return decision instanceof Correction ? toons.correct(toon, cuts) : toons.save(toon, cuts);
    }

    private long saveArticle(ArticleDecision decision, Article article) {
        if (decision instanceof Correction change) {
            if (!"POLICY_BRIEFING".equals(article.sourceProvider())
                    || new BigInteger(article.sourceRevision()).compareTo(new BigInteger(change.previousRevision())) <= 0
                    || articles.correct(change.articleId(), change.previousRevision(), article) != 1) {
                throw new IllegalStateException("이미 변경된 기사이거나 이전 차수입니다.");
            }
            return change.articleId();
        }
        articles.insert(article);
        return articles.findIdBySource(article.sourceProvider(), article.sourceArticleKey()).orElseThrow();
    }
}
