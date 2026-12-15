package io.newstoon.image;

import io.newstoon.ai.GenerationPolicy.Run;
import io.newstoon.storyboard.PanelPrompts;
import io.newstoon.storyboard.StoryboardDocument;
import io.newstoon.storyboard.StoryboardException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class PanelStoreTest {
    @TempDir
    Path root;

    @Test
    void mockProducesFourLocalPanelsWithNoPublicationUrls() throws IOException {
        var store = new PanelStore(root.toString());
        var service = new PanelImages(new PanelPrompts(), store);
        var doc = document();
        var result = service.generate(Run.mock(), doc, null, null);
        assertTrue(result.imageUrls().isEmpty());
        for (int i = 1; i <= 4; i++) {
            var file = root.resolve("mock").resolve(result.generationId()).resolve("0" + i + ".jpg");
            PanelCodec.validate(Files.readAllBytes(file), i);
        }
        assertThrows(IOException.class, () -> store.read(result.generationId(), "01.jpg"));
        assertFalse(Files.exists(root.resolve("images")));
        assertEmpty(root.resolve(".staging"));
    }

    @Test
    void invalidStoryboardNeverCreatesAnImageDirectory() throws IOException {
        var doc = document();
        var invalid = new StoryboardDocument(2, doc.request(), doc.storyboard(), doc.imageSpec());
        var service = new PanelImages(new PanelPrompts(), new PanelStore(root.toString()));
        assertThrows(StoryboardException.class, () -> service.generate(Run.mock(), invalid, null, null));
        assertEmpty(root);
    }

    @Test
    void unsupportedReferenceIsRejectedBeforeProducingFiles() throws IOException {
        var doc = document();
        var request = doc.request();
        var cast = request.characters().stream().map(c -> new StoryboardDocument.CharacterPreset(
                c.characterId(), c.displayName(), c.role(), c.appearance(), c.speechStyle(), "sample.png")).toList();
        var input = new StoryboardDocument.Request(request.article(), request.style(), cast);
        var withReference = new StoryboardDocument(1, input, doc.storyboard(), doc.imageSpec());
        var service = new PanelImages(new PanelPrompts(), new PanelStore(root.toString()));
        var error = assertThrows(PanelException.class, () -> service.generate(Run.mock(), withReference, null, null));
        assertEquals(PanelException.Reason.UNSUPPORTED_REFERENCE, error.reason());
        assertEmpty(root);
    }

    @Test
    void failedRevisionCleansOnlyStagedFilesAndPreviousVersionRemainsReadable() throws IOException {
        var store = new PanelStore(root.toString());
        var jpeg = MockPanel.render(1);
        var first = store.storePrepared(List.of(jpeg, jpeg, jpeg, jpeg));
        assertEquals("/images/toons/" + first.generationId() + "/04.jpg", first.imageUrls().getLast());
        assertThrows(PanelException.class, () -> store.storePrepared(List.of(jpeg, jpeg, jpeg)));
        var error = assertThrows(PanelException.class,
                () -> store.storePrepared(List.of(jpeg, jpeg, new byte[4], jpeg)));
        assertEquals(3, error.cutNo());
        assertEmpty(root.resolve(".staging"));
        try (var dirs = Files.list(root.resolve("images/toons"))) {
            assertEquals(List.of(first.generationId()), dirs.map(p -> p.getFileName().toString()).toList());
        }
        assertArrayEquals(jpeg, store.read(first.generationId(), "04.jpg"));
        assertThrows(IOException.class, () -> store.read(first.generationId(), "../04.jpg"));
        assertThrows(IOException.class, () -> store.read("../" + first.generationId(), "04.jpg"));
    }

    private static StoryboardDocument document() throws IOException {
        try (var in = PanelStoreTest.class.getResourceAsStream("/comic-generation/examples/onnuri.json")) {
            return JsonMapper.builder().build().readValue(Objects.requireNonNull(in), StoryboardDocument.class);
        }
    }

    private static void assertEmpty(Path path) throws IOException {
        try (var files = Files.list(path)) {
            assertTrue(files.findAny().isEmpty());
        }
    }
}
