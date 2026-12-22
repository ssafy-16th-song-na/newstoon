package io.newstoon.image;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.regex.Pattern;

import static io.newstoon.image.PanelException.Reason.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardOpenOption.CREATE_NEW;
import static java.nio.file.StandardOpenOption.READ;

@Component
public final class PanelStore {
    private static final List<String> NAMES = List.of("01.jpg", "02.jpg", "03.jpg", "04.jpg");
    private static final Pattern THUMBNAIL = Pattern.compile("/images/toons/([A-Za-z0-9_-]+)/01[.]jpg");
    private final Path root;
    private final PublishedPanels published;
    // 시연 자료 20~30건의 목록 및 이미지 조회 시 검증한 파일의 지문만 보관한다.
    private final Map<Path, byte[]> verified = Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Path, byte[]> eldest) {
            return size() > 256;
        }
    });

    public PanelStore(String directory) {
        this(directory, "");
    }

    @Autowired
    public PanelStore(@Value("${NEWSTOON_UPLOAD_ROOT:./uploads}") String directory,
                      @Value("${newstoon.media.origin:}") String origin) {
        root = Path.of(directory).toAbsolutePath().normalize();
        published = origin.isBlank() ? null : new PublishedPanels(origin);
    }

    /** MOCK은 별도 디렉터리에 저장하고 공개용 URL을 발급하지 않는다. */
    public record Stored(String generationId, List<String> imageUrls) { }

    public static final int MAX_PANEL_BYTES = PanelCodec.MAX_BYTES;

    /** 중복·이전 차수도 입력 파일 자체는 검사하되 새 폴더를 만들지 않는다. */
    public static void validatePrepared(List<byte[]> panels) {
        if (panels.size() != 4) {
            throw new PanelException(INVALID_IMAGE, 0);
        }
        for (int i = 0; i < panels.size(); i++) {
            PanelCodec.validate(panels.get(i), i + 1);
        }
    }

    /** 사전 제작물 등록(#60)도 생성 결과와 같은 검증·확정 절차를 사용한다. */
    public Stored storePrepared(List<byte[]> panels) {
        if (panels.size() != 4) {
            throw new PanelException(INVALID_IMAGE, 0);
        }
        return store(false, cut -> panels.get(cut - 1));
    }

    Stored store(boolean mock, IntFunction<byte[]> producer) {
        return store(mock, producer, ignored -> { });
    }

    Stored store(boolean mock, IntFunction<byte[]> producer, IntConsumer onStored) {
        // 공유 DB에 이 PC에서만 읽을 수 있는 파일 경로를 게시하지 않는다.
        if (!mock && published != null) throw new PanelException(STORAGE_FAILED, 0);
        String id = UUID.randomUUID().toString();
        Path stage = null;
        int cut = 0;
        try {
            Files.createDirectories(root);
            Path parent = mock ? directory(root, "mock") : directory(directory(root, "images"), "toons");
            stage = Files.createTempDirectory(directory(root, ".staging"), id + "-");
            for (cut = 1; cut <= 4; cut++) {
                byte[] image = producer.apply(cut);
                PanelCodec.validate(image, cut);
                Files.write(stage.resolve(NAMES.get(cut - 1)), image, CREATE_NEW);
                onStored.accept(cut);
            }
            cut = 0;
            // 같은 파일시스템의 완성된 디렉터리만 옮긴다. 기존 게시본은 변경하지 않는다.
            Path destination = Files.move(stage, parent.resolve(id), ATOMIC_MOVE);
            stage = null;
            // 이 트랜잭션에서 직접 만든 폴더만 정리한다. 이전 공개본과 입력 폴더는 건드리지 않는다.
            if (!mock && TransactionSynchronizationManager.isSynchronizationActive()) {
                cleanOnRollback(destination);
            }
            return new Stored(id, mock ? List.of()
                    : NAMES.stream().map(name -> "/images/toons/" + id + "/" + name).toList());
        } catch (IOException e) {
            System.getLogger(PanelStore.class.getName()).log(System.Logger.Level.WARNING,
                    "컷 저장 실패 step={0}, type={1}", cut, e.getClass().getSimpleName());
            throw new PanelException(STORAGE_FAILED, cut);
        } finally {
            if (stage != null) {
                clean(stage);
            }
        }
    }

    /** 이미지 단계와 게시 단계가 분리된 배치에서 아직 공개되지 않은 묶음에만 사용한다. */
    public void preparePublication(Stored stored) {
        String id = stored.generationId();
        if (!isComplete(stored.imageUrls()) || !stored.imageUrls().getFirst().equals("/images/toons/" + id + "/01.jpg")) {
            throw new PanelException(INVALID_IMAGE, 0);
        }
        cleanOnRollback(root.resolve("images").resolve("toons").resolve(id));
    }

    private static void cleanOnRollback(Path destination) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    clean(destination);
                }
            }
        });
    }

    private static Path directory(Path parent, String name) throws IOException {
        Path dir = Files.createDirectories(parent.resolve(name));
        if (!Files.isDirectory(dir, NOFOLLOW_LINKS)) {
            throw new IOException();
        }
        return dir;
    }

    private static void clean(Path stage) {
        try {
            for (String name : NAMES) {
                Files.deleteIfExists(stage.resolve(name));
            }
            Files.deleteIfExists(stage);
        } catch (IOException e) {
            // 원래 실패한 컷 정보를 유지한다. 임시 폴더는 조회 경로 밖에 있다.
            System.getLogger(PanelStore.class.getName()).log(System.Logger.Level.WARNING,
                    "미게시 컷 파일을 정리하지 못했습니다.");
        }
    }

    /** 컷 순서로 정렬된 DB 경로와 디스크의 공개용 네 장을 함께 확인한다. */
    public boolean isComplete(List<String> urls) {
        if (urls.size() != NAMES.size()) {
            return false;
        }
        var first = THUMBNAIL.matcher(urls.getFirst());
        if (!first.matches()) {
            return false;
        }
        String id = first.group(1);
        for (int i = 1; i < NAMES.size(); i++) {
            if (!urls.get(i).equals("/images/toons/" + id + "/" + NAMES.get(i))) {
                return false;
            }
        }
        return hasCompleteSet(id, false);
    }

    public boolean hasVariant(String id) {
        return hasCompleteSet(id, true);
    }

    private boolean hasCompleteSet(String id, boolean variant) {
        if (published != null) {
            try {
                return published.available(id, variant);
            } catch (IOException e) {
                // 원본 서버 장애를 빈 피드나 화풍 캐시 누락으로 처리하지 않는다.
                throw new PanelException(PanelException.Reason.REQUEST_FAILED, 0);
            }
        }
        try {
            read(id, NAMES.getFirst());
            return true;
        } catch (IOException | PanelException e) {
            return false;
        }
    }

    private void validateFile(Path path, byte[] data, int cut) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
            if (!Arrays.equals(digest, verified.get(path))) {
                PanelCodec.validate(data, cut);
                verified.put(path, digest);
            }
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public byte[] read(String id, String name) throws IOException {
        return read(id, name, false);
    }

    public byte[] readVariant(String id, String name) throws IOException {
        return read(id, name, true);
    }

    private byte[] read(String id, String name, boolean variant) throws IOException {
        if (!id.matches("[A-Za-z0-9_-]+") || !NAMES.contains(name)) {
            throw new IOException();
        }
        if (published != null) return published.fetch(id, name, variant);
        Path parent = root.resolve("images");
        Path toons = parent.resolve("toons");
        Path dir = toons.resolve(id);
        if (!Files.isDirectory(parent, NOFOLLOW_LINKS) || !Files.isDirectory(toons, NOFOLLOW_LINKS)
                || !Files.isDirectory(dir, NOFOLLOW_LINKS)) {
            throw new IOException();
        }
        // 등록 후 다른 컷이 사라지거나 손상된 경우에도 부분 공개하지 않는다.
        byte[] requested = null;
        for (int i = 0; i < NAMES.size(); i++) {
            String file = NAMES.get(i);
            Path path = dir.resolve(file);
            if (!Files.isRegularFile(path, NOFOLLOW_LINKS) || Files.size(path) > PanelCodec.MAX_BYTES) {
                throw new IOException();
            }
            try (var in = Files.newInputStream(path, READ, NOFOLLOW_LINKS)) {
                byte[] data = in.readNBytes(PanelCodec.MAX_BYTES + 1);
                validateFile(path, data, i + 1);
                if (file.equals(name)) {
                    requested = data;
                }
            }
        }
        return requested;
    }
}
