package io.newstoon.rag;

import io.newstoon.persistence.ArticleMapper;
import io.newstoon.rag.EvidenceStore.Changes;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

@Service
@Profile({"local", "test"})
public class EvidenceImporter {
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS).build();

    private record FileData(int schemaVersion, List<ArticleEvidence> articles) {}

    public record SourceKey(String provider, String articleKey, String revision) {}

    private final ArticleMapper articles;
    private final EvidenceStore store;

    EvidenceImporter(ArticleMapper articles, EvidenceStore store) {
        this.articles = articles;
        this.store = store;
    }

    @Transactional
    public Changes run(Path file) {
        return save(read(file));
    }

    @Transactional
    public Changes forSeed(Path file, Set<SourceKey> expected) {
        var data = read(file);
        var actual = data.articles().stream()
                .map(a -> new SourceKey(a.sourceProvider(), a.sourceArticleKey(), a.sourceRevision()))
                .collect(Collectors.toSet());
        if (!actual.equals(expected) || actual.size() != data.articles().size()) {
            throw new IllegalArgumentException("시드와 근거 자료의 기사 목록 또는 수정 차수가 다릅니다.");
        }
        return save(data);
    }

    private Changes save(FileData data) {
        var result = new Changes(0, 0, 0);
        var seen = new HashSet<Long>();
        for (var evidence : data.articles()) {
            var id = articles.findIdBySource(evidence.sourceProvider(), evidence.sourceArticleKey())
                    .orElseThrow(() -> new IllegalArgumentException("해당 기사를 먼저 등록하세요."));
            if (!seen.add(id)) throw new IllegalArgumentException("같은 기사 묶음이 반복됩니다.");
            result = result.plus(store.save(id, evidence));
        }
        return result;
    }

    private static FileData read(Path file) {
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("근거 자료 파일을 찾을 수 없습니다.");
        }
        try (var in = Files.newInputStream(file, NOFOLLOW_LINKS)) {
            var bytes = in.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("근거 자료는 4 MiB 이하여야 합니다.");
            var tree = JSON.readTree(bytes);
            if (!tree.path("schemaVersion").isIntegralNumber() || !tree.path("articles").isArray()) {
                throw new IllegalArgumentException("evidence.json 형식을 확인하세요.");
            }
            var data = JSON.treeToValue(tree, FileData.class);
            if (data.schemaVersion() != 1 || data.articles().isEmpty() || data.articles().contains(null)) {
                throw new IllegalArgumentException("버전 1의 기사별 근거 자료가 필요합니다.");
            }
            return data;
        } catch (IOException | JacksonException e) {
            throw new IllegalArgumentException("근거 자료의 파일 형식과 입력값을 확인하세요.");
        }
    }
}
