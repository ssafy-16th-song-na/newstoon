package io.newstoon.image;

import io.newstoon.persistence.NewsToonRepository;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

@RestController
final class PanelController {
    private final PanelStore store;
    private final NewsToonRepository toons;

    PanelController(PanelStore store, NewsToonRepository toons) {
        this.store = store;
        this.toons = toons;
    }

    @GetMapping("/images/toons/{generationId:[A-Za-z0-9_-]+}/{name:0[1-4][.]jpg}")
    ResponseEntity<byte[]> image(@PathVariable String generationId, @PathVariable String name) {
        if (!toons.hasPublishedImages(generationId)) {
            return ResponseEntity.notFound().build();
        }
        try {
            return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).body(store.read(generationId, name));
        } catch (IOException | PanelException e) {
            return ResponseEntity.notFound().build();
        }
    }
}
