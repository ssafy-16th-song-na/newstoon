package io.newstoon.seed;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;

/** 로컬 통계 시연 전용. 테스트 클래스 경로에서만 실행하며 운영 JAR에는 포함하지 않는다. */
public final class StatisticsDemo {
    private StatisticsDemo() { }

    public static void main(String[] args) throws Exception {
        if (args.length > 1) throw new IllegalArgumentException("국내·해외 각 한 건을 담은 시드 경로만 지정하세요.");
        var input = args.length == 0 ? null : Path.of(args[0]).toRealPath();
        var root = Files.createTempDirectory(Files.createDirectories(Path.of("target")), "statistics-demo-");
        var demo = new StatisticsApiTest();
        try {
            demo.startServer(root.toAbsolutePath(), 8000, input);
            demo.operator();
            demo.replaySample();
            demo.verifySample();
            System.out.println("Statistics demo ready: 2026-12-09 through 2026-12-10, 22 starts, 11 finishes.");
            new CountDownLatch(1).await();
        } finally {
            demo.stop();
        }
    }
}
