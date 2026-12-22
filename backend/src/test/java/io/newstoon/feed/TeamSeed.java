package io.newstoon.feed;

import io.newstoon.NewsToonApplication;
import io.newstoon.ai.GenerationPolicy.Source;
import io.newstoon.image.PanelStore;
import io.newstoon.persistence.Article;
import io.newstoon.persistence.ArticleMapper;
import io.newstoon.persistence.NewsToon;
import io.newstoon.persistence.NewsToonCut;
import io.newstoon.persistence.NewsToonRepository;
import io.newstoon.rag.ArticleEvidence.Document;
import io.newstoon.rag.EvidenceStore;
import io.newstoon.storyboard.StoryboardContract;
import io.newstoon.storyboard.StoryboardDocument;
import io.newstoon.storyboard.StoryboardDocument.Storyboard;
import io.newstoon.storyboard.StoryboardDocument.Style;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipFile;

/** 개발 DB 전용 등록기. 서버 JAR에 포함하지 않는다. */
public final class TeamSeed {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                    DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    record Art(UUID folder, List<String> sha256) {
        // 구형 팀 ZIP에서도 명시된 JPEG만 읽는다. 압축 안의 SQL, 패치, 스크립트는 사용하지 않는다.
        List<byte[]> read(ZipFile zip) throws IOException {
            if (sha256.size() != 4) throw new IllegalArgumentException("네 컷이 필요합니다. " + folder);
            var files = new ArrayList<byte[]>(4);
            for (int n = 1; n <= 4; n++) {
                String path = "uploads/images/toons/" + folder + "/0" + n + ".jpg";
                var entry = zip.getEntry(path);
                if (entry == null) entry = zip.getEntry("NewsToon-Team-v3/" + path);
                if (entry == null || entry.getSize() <= 0 || entry.getSize() > PanelStore.MAX_PANEL_BYTES) {
                    throw new IOException("이미지 누락 또는 크기 초과 " + path);
                }
                try (var stream = zip.getInputStream(entry)) {
                    var bytes = stream.readNBytes(PanelStore.MAX_PANEL_BYTES + 1);
                    if (bytes.length != entry.getSize() || !digest(bytes).equals(sha256.get(n - 1))) {
                        throw new IOException("이미지 불일치 " + path);
                    }
                    files.add(bytes);
                }
            }
            return files;
        }

        void verifyStored(PanelStore store, String id) throws IOException {
            for (int n = 1; n <= 4; n++) {
                String name = "0" + n + ".jpg";
                if (!digest(store.read(id, name)).equals(sha256.get(n - 1))) {
                    throw new IOException("기존 이미지를 보존합니다. 다른 이미지 " + id + "/" + name);
                }
            }
        }

        static String digest(byte[] bytes) {
            try {
                return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    record Variant(String style, Art art) {}
    record Item(String key, Article article, String category, String summary, String adaptation, Storyboard board,
                Style style, List<String> characters, Art original, List<Variant> variants, List<Document> documents) {}
    record Result(int articles, int variants, int documents, int updated) {}

    private final ArticleMapper articles;
    private final NewsToonRepository toons;
    private final FeedService feed;
    private final PanelStore panels;
    private final StoryboardContract contract;
    private final VariantStyles styles;
    private final VariantStore variants;
    private final EvidenceStore evidence;
    private final TransactionTemplate transaction;

    TeamSeed(ApplicationContext context) {
        articles = context.getBean(ArticleMapper.class);
        toons = context.getBean(NewsToonRepository.class);
        feed = context.getBean(FeedService.class);
        panels = context.getBean(PanelStore.class);
        contract = context.getBean(StoryboardContract.class);
        styles = context.getBean(VariantStyles.class);
        variants = context.getBean(VariantStore.class);
        evidence = context.getBean(EvidenceStore.class);
        transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
    }

    public static void importDemo(ApplicationContext context, Path manifest, Path archive) throws IOException {
        var items = JSON.readValue(manifest.toFile(), Item[].class);
        if (items.length != 11) throw new IllegalArgumentException("팀 시연 자료 11편이 필요합니다.");
        try (var zip = new ZipFile(archive.toFile())) {
            new TeamSeed(context).sync(List.of(items), zip);
        }
    }

    public static void main(String[] args) throws IOException {
        boolean postgres = args.length == 3 && "--postgres".equals(args[2]);
        if (args.length != 2 && !postgres) throw new IllegalArgumentException("TeamSeed <manifest> <ZIP> [--postgres]");
        var items = JSON.readValue(Path.of(args[0]).toFile(), Item[].class);
        var app = new SpringApplication(NewsToonApplication.class);
        app.setWebApplicationType(WebApplicationType.NONE);
        try (var zip = new ZipFile(args[1]);
             var context = app.run("--spring.profiles.active=" + (postgres ? "postgres" : "local"),
                     "--spring.config.location=classpath:/application.yml" + (postgres ? "" :
                             ",optional:file:./application-local.yml,optional:file:./config/application-local.yml"),
                     "--newstoon.batch.recover-on-startup=false",
                     "--spring.sql.init.mode=" + (postgres ? "never" : "always"),
                     "--spring.batch.jdbc.initialize-schema=" + (postgres ? "never" : "always"),
                     "--spring.batch.job.enabled=false", "--NEWSTOON_GMS_ENABLED=false", "--NEWSTOON_CHAT_ENABLED=false",
                     "--spring.main.banner-mode=off", "--logging.level.root=WARN")) {
            if (postgres) {
                var db = context.getBean(org.springframework.jdbc.core.JdbcTemplate.class);
                if (!Boolean.TRUE.equals(db.queryForObject("""
                        SELECT current_database() = 'newstoon' AND current_schema() = 'public'
                           AND NOT EXISTS (SELECT 1 FROM batch_job_execution WHERE status IN ('STARTING','STARTED','STOPPING'))
                        """, Boolean.class))) {
                    throw new IllegalStateException("대상 DB 이름, 스키마와 배치 진행 상태를 확인하세요.");
                }
            }
            var result = new TeamSeed(context).sync(List.of(items), zip);
            System.out.printf("팀 자료 %d편 확인 · 신규 %d편 · 추가 화풍 %d세트 · 근거 신규 %d건, 보완 %d건%n",
                    items.length, result.articles(), result.variants(), result.documents(), result.updated());
        }
    }

    Result sync(List<Item> items, ZipFile zip) {
        if (items.isEmpty()) throw new IllegalArgumentException("빈 팀 자료입니다.");
        return transaction.execute(status -> {
            int added = 0, sets = 0, documents = 0, updated = 0;
            var ids = new HashSet<Long>();
            for (var item : items) {
                try {
                    var a = item.article();
                    var bytes = item.original().read(zip);
                    long id = articles.findIdBySource(a.sourceProvider(), a.sourceArticleKey()).orElseGet(() -> {
                        articles.insert(a);
                        return articles.findIdBySource(a.sourceProvider(), a.sourceArticleKey()).orElseThrow();
                    });
                    if (!ids.add(id) || !articles.findById(id).orElseThrow().equals(a)) {
                        throw new IllegalArgumentException("기존 원문과 다르거나 기사 키가 중복됐습니다.");
                    }
                    var published = toons.findIdByArticle(id);
                    long toonId = published.orElseGet(() -> insertToon(id, item, bytes));
                    if (published.isEmpty()) added++;
                    var toon = toons.findById(toonId).orElseThrow();
                    if (toon.generationSource() != Source.PREGENERATED || !item.category().equals(toon.category())
                            || !item.board().headline().equals(toon.title())) {
                        throw new IllegalArgumentException("기존 게시본을 덮어쓸 수 없습니다.");
                    }
                    var cuts = feed.detail(toonId).orElseThrow().cuts();
                    var captions = item.board().cuts().stream().map(c -> c.overlay().captionText()).toList();
                    if (!captions.equals(cuts.stream().map(FeedService.Cut::captionText).toList())) {
                        throw new IllegalArgumentException("기존 게시본의 대사가 다릅니다.");
                    }
                    String folder = cuts.getFirst().imageUrl().split("/")[3];
                    item.original().verifyStored(panels, folder);
                    var choices = new HashSet<String>();
                    for (var variant : item.variants()) {
                        if (!choices.add(variant.style())) throw new IllegalArgumentException("화풍 중복");
                        var images = variant.art().read(zip);
                        var plan = variants.plan(toonId, styles.select(variant.style(), null, null), null);
                        var view = plan.hit();
                        if (view == null) {
                            var doc = contract.parse(plan.request(), JSON.writeValueAsString(item.board()));
                            view = variants.save(plan, doc, images, Source.PREGENERATED.name());
                            sets++;
                        }
                        if (!captions.equals(view.cuts().stream().map(FeedService.Cut::captionText).toList())) {
                            throw new IllegalArgumentException("기존 화풍의 대사가 다릅니다.");
                        }
                        variant.art().verifyStored(panels, view.variantId());
                    }
                    var change = evidence.supplement(id, item.documents());
                    documents += change.inserted();
                    updated += change.updated();
                } catch (IOException | RuntimeException e) {
                    throw new IllegalStateException("팀 자료 등록 실패 " + item.key(), e);
                }
            }
            return new Result(added, sets, documents, updated);
        });
    }

    private long insertToon(long articleId, Item item, List<byte[]> bytes) {
        var cast = item.characters().stream().map(id -> contract.characters().stream()
                .filter(c -> id.equals(c.characterId())).findFirst().orElseThrow()).toList();
        var request = contract.variantRequest(item.article(), item.style(), cast);
        var doc = contract.parse(request, JSON.writeValueAsString(item.board()));
        var stored = panels.storePrepared(bytes);
        var cuts = doc.storyboard().cuts().stream().map(c -> {
            var overlay = c.overlay();
            var speaker = cast.stream().filter(p -> p.characterId().equals(overlay.speakerId()))
                    .map(StoryboardDocument.CharacterPreset::displayName).findFirst().orElse(null);
            return new NewsToonCut(c.cutOrder(), stored.imageUrls().get(c.cutOrder() - 1), c.action(),
                    overlay.bubbleType(), speaker, overlay.captionText(), overlay.note());
        }).toList();
        return toons.save(new NewsToon(articleId, doc.storyboard().headline(), item.summary(), item.category(), item.adaptation(),
                Source.PREGENERATED, JSON.writeValueAsString(doc)), cuts);
    }
}
