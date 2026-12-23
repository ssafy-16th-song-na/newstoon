package io.newstoon.image;

import io.newstoon.ai.GenerationPolicy.Mode;
import io.newstoon.ai.GenerationPolicy.Run;
import io.newstoon.storyboard.PanelPrompts;
import io.newstoon.storyboard.StoryboardDocument;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.IntConsumer;

@Service
public final class PanelImages {
    private final PanelPrompts prompts;
    private final PanelStore store;
    private final Path doodleFile;

    public PanelImages(PanelPrompts prompts, PanelStore store) {
        this(prompts, store, "./config/dooly-douner.png");
    }

    @Autowired
    public PanelImages(PanelPrompts prompts, PanelStore store,
                       @Value("${NEWSTOON_DOODLE_REFERENCE:./config/dooly-douner.png}") String doodlePath) {
        this.prompts = prompts;
        this.store = store;
        this.doodleFile = Path.of(doodlePath);
    }

    /** 운영자가 배치한 PNG만 읽는다. 대본이나 클라이언트의 경로는 사용하지 않는다. */
    public byte[] loadDoodleReference() {
        if (Files.notExists(doodleFile)) return null;
        try (var in = Files.newInputStream(doodleFile, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            int limit = 4 * 1024 * 1024;
            byte[] png = in.readNBytes(limit + 1);
            byte[] signature = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
            if (png.length > limit || !Arrays.equals(Arrays.copyOf(png, 8), signature)) {
                throw new PanelException(PanelException.Reason.INVALID_IMAGE, 0);
            }
            PanelCodec.decode(png, 0, false);
            return png;
        } catch (IOException e) {
            throw new PanelException(PanelException.Reason.INVALID_IMAGE, 0);
        }
    }

    public PanelStore.Stored generate(Run run, StoryboardDocument document, String size, String quality) {
        return generate(run, document, size, quality, ignored -> { });
    }

    public PanelStore.Stored generate(Run run, StoryboardDocument document, String size, String quality,
                                     IntConsumer onStored) {
        return generate(run, document, size, quality, null, List.of(), (cut, jpeg) -> { }, onStored);
    }

    public PanelStore.Stored generate(Run run, StoryboardDocument document, String size, String quality,
                                     byte[] reference, List<byte[]> completed, BiConsumer<Integer, byte[]> checkpoint,
                                     IntConsumer onStored) {
        // 네 장의 입력을 먼저 확인해 뒤쪽 컷의 오류로 앞쪽 컷만 과금되는 상황을 피한다.
        var scenes = prompts.build(document, reference != null);
        boolean mock = run.mode() == Mode.MOCK;
        var images = mock ? null : run.claimImages(document, size, quality, completed.size());
        return store.store(mock, cut -> {
            if (cut <= completed.size()) return completed.get(cut - 1);
            var jpeg = mock ? MockPanel.render(cut) : images.generate(cut, scenes.get(cut - 1), reference,
                    original -> PanelCodec.normalize(original, cut));
            checkpoint.accept(cut, jpeg);
            return jpeg;
        }, onStored);
    }
}
