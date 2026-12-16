package io.newstoon;

import io.newstoon.seed.SeedImporter;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

@SpringBootApplication
public class NewsToonApplication {

    public static void main(String[] args) {
        var options = new DefaultApplicationArguments(args);
        if (!options.containsOption("import-seed")) {
            SpringApplication.run(NewsToonApplication.class, args);
            return;
        }

        var roots = options.getOptionValues("import-seed");
        if (roots.size() != 1 || roots.getFirst().isBlank()) {
            throw new IllegalArgumentException("--import-seed=./seed 형식으로 루트 폴더 한 곳을 지정하세요.");
        }
        var application = new SpringApplication(NewsToonApplication.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        boolean failed;
        try (var context = application.run(args)) {
            if (!context.getEnvironment().matchesProfiles("local")) {
                throw new IllegalStateException("자료 등록은 local 프로필에서만 실행할 수 있습니다.");
            }
            var report = context.getBean(SeedImporter.class).run(Path.of(roots.getFirst()));
            var output = new PrintWriter(System.out, true, StandardCharsets.UTF_8);
            report.entries().forEach(item ->
                    output.printf("%s %s %s%n", item.status(), item.folder(), item.detail()));
            output.println(report.summary());
            failed = report.failed();
        }
        if (failed) {
            System.exit(1);
        }
    }
}
