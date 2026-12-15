package io.newstoon.image;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.IntFunction;

import static io.newstoon.image.PanelException.Reason.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardOpenOption.CREATE_NEW;
import static java.nio.file.StandardOpenOption.READ;

@Component
public final class PanelStore {
    private static final List<String> NAMES = List.of("01.jpg", "02.jpg", "03.jpg", "04.jpg");
    private final Path root;

    public PanelStore(@Value("${NEWSTOON_UPLOAD_ROOT:./uploads}") String directory) {
        root = Path.of(directory).toAbsolutePath().normalize();
    }

    /** MOCK은 별도 디렉터리에 저장하고 공개용 URL을 발급하지 않는다. */
    public record Stored(String generationId, List<String> imageUrls) { }

    /** 사전 제작물 등록(#60)도 생성 결과와 같은 검증·확정 절차를 사용한다. */
    public Stored storePrepared(List<byte[]> panels) {
        if (panels.size() != 4) {
            throw new PanelException(INVALID_IMAGE, 0);
        }
        return store(false, cut -> panels.get(cut - 1));
    }

    Stored store(boolean mock, IntFunction<byte[]> producer) {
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
            }
            cut = 0;
            // 같은 파일시스템의 완성된 디렉터리만 옮긴다. 기존 게시본은 변경하지 않는다.
            Files.move(stage, parent.resolve(id), ATOMIC_MOVE);
            stage = null;
            return new Stored(id, mock ? List.of()
                    : NAMES.stream().map(name -> "/images/toons/" + id + "/" + name).toList());
        } catch (IOException e) {
            throw new PanelException(STORAGE_FAILED, cut);
        } finally {
            if (stage != null) {
                clean(stage);
            }
        }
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
                    "임시 컷 파일을 정리하지 못했습니다.");
        }
    }

    byte[] read(String id, String name) throws IOException {
        if (!id.matches("[A-Za-z0-9_-]+") || !NAMES.contains(name)) {
            throw new IOException();
        }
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
                PanelCodec.validate(data, i + 1);
                if (file.equals(name)) {
                    requested = data;
                }
            }
        }
        return requested;
    }
}
