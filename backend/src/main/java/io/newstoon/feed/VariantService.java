package io.newstoon.feed;

import io.newstoon.image.PanelStore;
import io.newstoon.storyboard.StoryboardDocument;
import io.newstoon.storyboard.StoryboardDocument.CharacterPreset;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

@Service
public final class VariantService {
    private final VariantStyles styles;
    private final VariantStore store;
    private final LocalVariantProcessor local;
    // 단일 프로세스 H2 환경. 같은 조합과 같은 회원의 직접 입력은 순서대로 처리한다.
    private final Object[] locks = Stream.generate(Object::new).limit(64).toArray();

    VariantService(VariantStyles styles, VariantStore store, LocalVariantProcessor local) {
        this.styles = styles;
        this.store = store;
        this.local = local;
    }

    VariantStyles.Catalog catalog() {
        return styles.catalog(local.configured());
    }

    VariantStore.View find(long toonId, String styleKey, List<String> ids) {
        var choice = styles.select(styleKey, ids, null);
        var result = store.plan(toonId, choice, null).hit();
        if (result == null) throw VariantException.unavailable();
        return result;
    }

    VariantStore.View create(long toonId, long user, String styleKey, List<String> ids, String customPrompt) {
        var choice = styles.select(styleKey, ids, customPrompt);
        Long owner = choice.custom() ? user : null;
        int group = owner == null ? Objects.hash(toonId, choice) : owner.hashCode();
        synchronized (locks[Math.floorMod(group, locks.length)]) {
            var plan = store.plan(toonId, choice, owner);
            if (plan.hit() != null) return plan.hit();
            if (!local.configured()) throw VariantException.unavailable();
            if (owner != null) store.checkLimit(owner, VariantStore.today());
            // 로컬 처리기를 기다리는 동안 DB 커넥션이나 게시본 잠금을 잡지 않는다.
            var result = local.generate(plan.request(), styles.version);
            return store.save(plan, result.document(), result.images(), "LOCAL");
        }
    }

    /** 로컬 등록 전용. 검증된 대본도 현재 프리셋의 전체 설정 및 기사 차수와 일치해야 한다. */
    public String register(long toonId, String version, StoryboardDocument document, List<byte[]> images) {
        if (!styles.version.equals(version)) throw VariantException.unavailable();
        var request = document.request();
        var ids = request.characters().stream().map(CharacterPreset::characterId).toList();
        var choice = styles.select(request.style().styleKey(), ids, null);
        var plan = store.plan(toonId, choice, null);
        if (!request.equals(plan.request())) throw VariantException.unavailable();
        if (plan.hit() != null) {
            PanelStore.validatePrepared(images);
            return plan.hit().variantId();
        }
        return store.save(plan, document, images, "PREGENERATED").variantId();
    }
}
