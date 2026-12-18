package io.newstoon.seed;

import io.newstoon.feed.VariantService;
import io.newstoon.image.PanelStore;
import io.newstoon.persistence.ArticleMapper;
import io.newstoon.persistence.NewsToonRepository;
import io.newstoon.storyboard.StoryboardContract;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

@Service
@Profile({"local", "test"})
public final class VariantImporter {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private final ArticleMapper articles;
    private final NewsToonRepository toons;
    private final StoryboardContract contract;
    private final VariantService service;

    VariantImporter(ArticleMapper articles, NewsToonRepository toons, StoryboardContract contract, VariantService service) {
        this.articles = articles;
        this.toons = toons;
        this.contract = contract;
        this.service = service;
    }

    public String run(Path dir) {
        try {
            if (!Files.isDirectory(dir, NOFOLLOW_LINKS)) throw new IOException();
            var manifest = JSON.readTree(SeedImporter.read(dir, "variant.json", 4096));
            if (manifest.size() != 2 || !"PREGENERATED".equals(manifest.path("generationSource").asString(""))
                    || !manifest.path("promptVersion").isString()) {
                throw new IllegalArgumentException("사전 제작 변형의 출처와 프롬프트 버전을 확인하세요.");
            }
            var bytes = SeedImporter.read(dir, "storyboard.json", 1024 * 1024);
            var source = JSON.readTree(bytes).at("/request/article");
            long id = articles.findIdBySource(source.path("sourceProvider").asString(""),
                    source.path("articleId").asString("")).orElseThrow();
            long toonId = toons.findIdByArticle(id).orElseThrow();
            var document = contract.prepared(bytes, articles.findById(id).orElseThrow());
            var images = new ArrayList<byte[]>(4);
            for (int i = 1; i <= 4; i++) {
                images.add(SeedImporter.read(dir, "0" + i + ".jpg", PanelStore.MAX_PANEL_BYTES));
            }
            return service.register(toonId, manifest.get("promptVersion").asString(), document, images);
        } catch (IOException e) {
            throw new UncheckedIOException("변형 등록 폴더의 대본과 네 컷을 확인하세요.", e);
        }
    }
}
