package io.newstoon.image;

import io.newstoon.ai.GenerationPolicy.Mode;
import io.newstoon.ai.GenerationPolicy.Run;
import io.newstoon.storyboard.PanelPrompts;
import io.newstoon.storyboard.StoryboardDocument;
import org.springframework.stereotype.Service;

import java.util.function.IntConsumer;

@Service
public final class PanelImages {
    private final PanelPrompts prompts;
    private final PanelStore store;

    public PanelImages(PanelPrompts prompts, PanelStore store) {
        this.prompts = prompts;
        this.store = store;
    }

    public PanelStore.Stored generate(Run run, StoryboardDocument document, String size, String quality) {
        return generate(run, document, size, quality, ignored -> { });
    }

    public PanelStore.Stored generate(Run run, StoryboardDocument document, String size, String quality,
                                     IntConsumer onStored) {
        // 네 장의 입력을 먼저 확인해 뒤쪽 컷의 오류로 앞쪽 컷만 과금되는 상황을 피한다.
        var scenes = prompts.build(document);
        if (run.mode() == Mode.MOCK) {
            return store.store(true, MockPanel::render, onStored);
        }
        var images = run.claimImages(document, size, quality);
        return store.store(false, cut -> images.generate(cut, scenes.get(cut - 1),
                original -> PanelCodec.normalize(original, cut)), onStored);
    }
}
