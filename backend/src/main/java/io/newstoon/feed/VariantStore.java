package io.newstoon.feed;

import io.newstoon.feed.FeedService.Cut;
import io.newstoon.feed.VariantMapper.Row;
import io.newstoon.image.PanelException;
import io.newstoon.image.PanelStore;
import io.newstoon.persistence.ArticleMapper;
import io.newstoon.storyboard.StoryboardContract;
import io.newstoon.storyboard.StoryboardDocument;
import io.newstoon.storyboard.StoryboardDocument.CharacterPreset;
import io.newstoon.storyboard.StoryboardDocument.Request;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
class VariantStore {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final FeedService feed;
    private final ArticleMapper articles;
    private final VariantMapper mapper;
    private final PanelStore panels;
    private final StoryboardContract contract;
    private final VariantStyles styles;

    VariantStore(FeedService feed, ArticleMapper articles, VariantMapper mapper, PanelStore panels,
                 StoryboardContract contract, VariantStyles styles) {
        this.feed = feed;
        this.articles = articles;
        this.mapper = mapper;
        this.panels = panels;
        this.contract = contract;
        this.styles = styles;
    }

    record View(String variantId, String toonId, String sourceRevision, String styleKey, List<String> characterIds,
                String promptVersion, String generationSource, boolean cached, List<Cut> cuts) { }
    record Plan(long toonId, long articleId, Request request, Long owner, String key, View hit) { }
    private record Identity(long articleId, Request request, String promptVersion, Long owner) { }

    // 원문 차수와 캐릭터 외형, 말투, 순서까지 포함한다. 직접 입력 원문은 DB에 남기지 않는다.
    private String key(long articleId, Request request, Long owner) {
        try {
            byte[] input = JSON.writeValueAsBytes(new Identity(articleId, request, styles.version, owner));
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Plan plan(long toonId, VariantStyles.Choice choice, Long owner) {
        if (!feed.isPublished(toonId)) throw VariantException.missing();
        long articleId = mapper.articleId(toonId).orElseThrow(VariantException::missing);
        var article = articles.findById(articleId).orElseThrow(VariantException::missing);
        var request = contract.variantRequest(article, choice.style(), choice.characters());
        String key = key(articleId, request, owner);
        return new Plan(toonId, articleId, request, owner, key, lookup(toonId, key, owner, request));
    }

    private View lookup(long toonId, String key, Long owner, Request request) {
        var row = mapper.find(toonId, key, styles.version, owner).orElse(null);
        if (row == null) return null;
        var cuts = List.of(JSON.readValue(row.cutsJson(), Cut[].class));
        if (cuts.size() != 4) return null;
        for (int i = 0; i < cuts.size(); i++) {
            if (cuts.get(i).cutOrder() != i + 1 ||
                    !cuts.get(i).imageUrl().equals(url(row.generationId(), i + 1))) return null;
        }
        if (!panels.hasVariant(row.generationId())) return null;
        return view(row, request, cuts, true);
    }

    private static String url(String id, int order) {
        return "/images/variants/" + id + "/0" + order + ".jpg";
    }

    private View view(Row row, Request request, List<Cut> cuts, boolean cached) {
        var ids = request.characters().stream().map(CharacterPreset::characterId).toList();
        return new View(row.generationId(), Long.toString(row.toonId()), row.sourceRevision(), row.styleKey(),
                ids, row.promptVersion(), row.generationSource(), cached, cuts);
    }

    int checkLimit(long owner, LocalDate day) {
        int used = mapper.used(owner, day).orElse(0);
        if (used >= VariantStyles.DAILY_LIMIT) throw VariantException.limit();
        return used;
    }

    static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Seoul"));
    }

    @Transactional
    public View save(Plan plan, StoryboardDocument document, List<byte[]> images, String source) {
        if (!feed.lockPublished(plan.toonId())) throw VariantException.missing();
        long current = mapper.articleId(plan.toonId()).orElseThrow(VariantException::missing);
        var article = articles.findById(current).orElseThrow(VariantException::missing);
        if (current != plan.articleId() || !Objects.equals(article.sourceRevision(), plan.request().article().sourceRevision())
                || !plan.request().equals(document.request())) throw VariantException.unavailable();

        View hit = lookup(plan.toonId(), plan.key(), plan.owner(), plan.request());
        if (hit != null) return hit;
        if (plan.owner() != null) {
            mapper.lockUser(plan.owner()).orElseThrow(VariantException::unavailable);
            LocalDate day = today();
            mapper.recordUsage(plan.owner(), day, checkLimit(plan.owner(), day) + 1);
        }

        // PanelStore는 네 장을 모두 검증하고 트랜잭션 롤백 시 새 폴더만 회수한다.
        var stored = panels.storePrepared(images);
        var cast = plan.request().characters().stream()
                .collect(Collectors.toMap(CharacterPreset::characterId, CharacterPreset::displayName));
        var cuts = document.storyboard().cuts().stream().map(c -> {
            var overlay = c.overlay();
            return new Cut(c.cutOrder(), c.beat(), url(stored.generationId(), c.cutOrder()), c.action(),
                    overlay.bubbleType(), cast.get(overlay.speakerId()), overlay.captionText(), overlay.note());
        }).toList();
        var row = new Row(stored.generationId(), plan.toonId(), article.sourceRevision(), styles.version,
                plan.request().style().styleKey(), plan.key(), plan.owner(), source, JSON.writeValueAsString(cuts));
        mapper.save(row);
        return view(row, plan.request(), cuts, false);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public byte[] image(String id, String name, Long viewer) {
        var row = mapper.image(id, styles.version, viewer).orElseThrow(VariantException::missing);
        if (!feed.isPublished(row.toonId())) throw VariantException.missing();
        try {
            return panels.readVariant(id, name);
        } catch (IOException | PanelException e) {
            throw VariantException.missing();
        }
    }
}
