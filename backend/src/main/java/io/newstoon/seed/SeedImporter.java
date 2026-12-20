package io.newstoon.seed;

import io.newstoon.collection.ArticleDecision;
import io.newstoon.collection.ArticleEligibility;
import io.newstoon.image.PanelException;
import io.newstoon.image.PanelStore;
import io.newstoon.persistence.Article;
import io.newstoon.persistence.NewsToonPublisher;
import io.newstoon.rag.EvidenceImporter;
import io.newstoon.rag.EvidenceImporter.SourceKey;
import io.newstoon.rag.EvidenceStore.Changes;
import io.newstoon.storyboard.StoryboardContract;
import io.newstoon.storyboard.StoryboardException;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static io.newstoon.collection.ArticleDecision.SkipReason.*;
import static io.newstoon.seed.SeedImporter.Status.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

@Service
@Profile({"local", "test"})
public final class SeedImporter {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS).build();
    private static final Set<String> DOMESTIC = Set.of("POLICY", "ECONOMY", "IT", "SOCIETY");
    private static final List<String> REQUIRED = List.of("sourceProvider", "sourceArticleKey", "sourceLang",
            "title", "body", "publisher", "publishedDate", "sourceUrl", "licenseCode", "licenseUrl");
    private final ArticleEligibility eligibility;
    private final StoryboardContract contract;
    private final NewsToonPublisher publisher;
    private final EvidenceImporter evidence;

    SeedImporter(ArticleEligibility eligibility, StoryboardContract contract, NewsToonPublisher publisher,
                 EvidenceImporter evidence) {
        this.eligibility = eligibility;
        this.contract = contract;
        this.publisher = publisher;
        this.evidence = evidence;
    }

    private record Input(Article article, String category, String rightsHtml) { }

    public enum Status { IMPORTED, CORRECTED, SKIPPED, FAILED }

    public record Entry(String folder, Status status, String detail) { }

    public record Report(List<Entry> entries, Changes documents) {
        public long count(Status status) {
            return entries.stream().filter(item -> item.status() == status).count();
        }

        public boolean failed() {
            return count(FAILED) > 0;
        }

        public String summary() {
            var articles = "신규 %d건 · 정정 %d건 · 건너뜀 %d건 · 실패 %d건".formatted(
                    count(IMPORTED), count(CORRECTED), count(SKIPPED), count(FAILED));
            if (documents == null) return articles;
            return articles + "%n근거 자료 신규 %d건 · 갱신 %d건 · 변경 없음 %d건".formatted(
                    documents.inserted(), documents.updated(), documents.unchanged());
        }
    }

    public Report run(Path root) {
        List<Entry> results = new ArrayList<>();
        var sources = new HashSet<SourceKey>();
        if (Files.isDirectory(root, NOFOLLOW_LINKS)) {
            scan(root.resolve("policy"), "POLICY_BRIEFING", results, sources);
            scan(root.resolve("global-voices"), "GLOBAL_VOICES", results, sources);
        }
        if (results.isEmpty()) {
            results.add(new Entry("seed", FAILED, "NO_INPUT"));
        }
        // 재등록으로 건너뛴 기사도 누락된 문단을 복원할 수 있어야 한다.
        var file = root.resolve("evidence.json");
        Changes changes = null;
        if (results.stream().noneMatch(e -> e.status() == FAILED) && !Files.notExists(file, NOFOLLOW_LINKS)) {
            changes = evidence.forSeed(file, sources);
        }
        return new Report(List.copyOf(results), changes);
    }

    private void scan(Path group, String provider, List<Entry> results, Set<SourceKey> sources) {
        if (Files.notExists(group, NOFOLLOW_LINKS)) {
            return;
        }
        String name = group.getFileName().toString();
        if (!Files.isDirectory(group, NOFOLLOW_LINKS)) {
            results.add(new Entry(name, FAILED, "INVALID_DIRECTORY"));
            return;
        }
        try (var children = Files.list(group)) {
            for (Path dir : children.sorted().toList()) {
                String alias = dir.getFileName().toString().replaceAll("\\p{Cntrl}", "_");
                if (Files.isDirectory(dir, NOFOLLOW_LINKS)) {
                    results.add(register(dir, name + "/" + alias, provider, sources));
                } else if (Files.isSymbolicLink(dir)) {
                    results.add(new Entry(name + "/" + alias, FAILED, "INVALID_DIRECTORY"));
                }
            }
        } catch (IOException | UncheckedIOException e) {
            results.add(new Entry(name, FAILED, "UNREADABLE_DIRECTORY"));
        }
    }

    private Entry register(Path dir, String folder, String provider, Set<SourceKey> sources) {
        String file = "article.json";
        try {
            var tree = JSON.readTree(read(dir, file, 4 * 1024 * 1024));
            var metadata = tree.path("article");
            if (!tree.path("category").isString() || REQUIRED.stream().anyMatch(key -> !metadata.path(key).isString())
                    || !textOrNull(metadata.path("author")) || !textOrNull(metadata.path("sourceRevision"))) {
                return new Entry(folder, FAILED, "INVALID_ARTICLE");
            }
            var input = JSON.treeToValue(tree, Input.class);
            Article article = input.article();
            boolean global = "GLOBAL_VOICES".equals(provider);
            if (!provider.equals(article.sourceProvider())
                    || !(global ? "GLOBAL".equals(input.category()) : DOMESTIC.contains(input.category()))
                    || (article.author() != null && article.author().isBlank())) {
                return new Entry(folder, FAILED, "INVALID_ARTICLE");
            }

            var decision = eligibility.evaluatePrepared(article, input.rightsHtml());
            if (decision instanceof ArticleDecision.Skipped skip
                    && skip.reason() != DUPLICATE && skip.reason() != OUTDATED_REVISION) {
                return new Entry(folder, FAILED, skip.reason().name());
            }

            file = "storyboard.json";
            var document = contract.prepared(read(dir, file, 1024 * 1024), article);
            var panels = new ArrayList<byte[]>(4);
            for (int i = 1; i <= 4; i++) {
                file = "0" + i + ".jpg";
                panels.add(read(dir, file, PanelStore.MAX_PANEL_BYTES));
            }
            sources.add(new SourceKey(provider, article.sourceArticleKey(), article.sourceRevision()));
            if (decision instanceof ArticleDecision.Skipped skip) {
                PanelStore.validatePrepared(panels);
                return new Entry(folder, SKIPPED, skip.reason().name());
            }
            long toonId = publisher.publishPrepared(decision, document, input.category(), panels);
            return new Entry(folder, decision instanceof ArticleDecision.Correction ? CORRECTED : IMPORTED,
                    "toonId=" + toonId);
        } catch (IOException e) {
            return new Entry(folder, FAILED, "UNREADABLE_OR_OVERSIZED " + file);
        } catch (JacksonException e) {
            return new Entry(folder, FAILED, "INVALID_JSON " + file);
        } catch (StoryboardException e) {
            return new Entry(folder, FAILED, "STORYBOARD_" + e.reason());
        } catch (PanelException e) {
            return new Entry(folder, FAILED, e.reason() + " cut=" + e.cutNo());
        } catch (DataAccessException | TransactionException | IllegalStateException | IllegalArgumentException e) {
            return new Entry(folder, FAILED, "PUBLICATION_FAILED");
        }
    }

    private static boolean textOrNull(JsonNode value) {
        return value.isString() || value.isNull();
    }

    static byte[] read(Path dir, String file, int maxBytes) throws IOException {
        var path = dir.resolve(file);
        if (!Files.isRegularFile(path, NOFOLLOW_LINKS)) {
            throw new IOException();
        }
        try (var input = Files.newInputStream(path, NOFOLLOW_LINKS)) {
            var bytes = input.readNBytes(maxBytes + 1);
            if (bytes.length > maxBytes) {
                throw new IOException();
            }
            return bytes;
        }
    }
}
