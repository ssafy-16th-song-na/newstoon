package io.newstoon.ai;

import io.newstoon.NewsToonApplication;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class GenerationTestSupport {
    private GenerationTestSupport() { }

    static final AiUsage.ArticleRef ARTICLE = new AiUsage.ArticleRef("POLICY_BRIEFING", "42", "1", null);
    static final AiUsage TEST_USAGE = new AiUsage() {
        @Override
        public boolean begin(Attempt attempt, GenerationPolicy.Mode mode, GenerationPolicy.Source source,
                             boolean cacheHit) {
            return true;
        }

        @Override
        public void finish(Attempt attempt, Outcome outcome, Reading reading) { }
    };

    public static ConfigurableApplicationContext testApplication(String... args) {
        var env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        return new SpringApplicationBuilder(NewsToonApplication.class)
                .environment(env).web(WebApplicationType.NONE).bannerMode(Banner.Mode.OFF)
                .properties("logging.level.root=WARN", "spring.config.location=classpath:/,classpath:/config/").run(args);
    }

    static Map<String, Object> options(String url) {
        var options = new HashMap<String, Object>();
        options.put("NEWSTOON_GMS_ENABLED", "true");
        options.put("NEWSTOON_GMS_MAX_ARTICLES", "1");
        options.put("NEWSTOON_GMS_MAX_IMAGES", "4");
        options.put("NEWSTOON_STORYBOARD_BASE_URL", url);
        options.put("NEWSTOON_STORYBOARD_MODEL", "mock-news");
        options.put("NEWSTOON_STORYBOARD_API_KEY", "sample-only");
        options.put("NEWSTOON_IMAGE_BASE_URL", url);
        options.put("NEWSTOON_IMAGE_MODEL", "mock-image");
        options.put("NEWSTOON_IMAGE_API_KEY", "sample-image");
        options.put("NEWSTOON_IMAGE_SIZES", "1024x1536");
        options.put("NEWSTOON_IMAGE_QUALITIES", "low");
        return options;
    }

    public static void authenticate(String role) {
        var auth = UsernamePasswordAuthenticationToken.authenticated("tester", null,
                List.of(new SimpleGrantedAuthority(role)));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    public static GenerationPolicy loopbackPolicy(int port, AiUsage usage, Map<String, Object> settings) {
        String url = "http://127.0.0.1:" + port + "/v1";
        settings.putAll(options(url));
        return new GenerationPolicy(AiSettingsTest.settings(settings), usage, url);
    }

    public static GenerationPolicy.Run start(String url, Map<String, String> storyboard) {
        return start(url, storyboard, TEST_USAGE, AiUsage.Generation.create());
    }

    static GenerationPolicy.Run start(String url, Map<String, String> storyboard,
                                      AiUsage usage, AiUsage.Generation generation) {
        if (!url.startsWith("http://127.0.0.1:")) {
            throw new IllegalArgumentException("테스트 서버 주소를 확인하세요.");
        }
        var values = options(url);
        values.keySet().removeIf(k -> k.startsWith("NEWSTOON_STORYBOARD_"));
        storyboard.forEach((key, value) -> values.put("NEWSTOON_STORYBOARD_" + key, value));
        try {
            authenticate("ROLE_ADMIN");
            return new GenerationPolicy(AiSettingsTest.settings(values), usage, url)
                    .start(GenerationPolicy.Mode.GMS, generation);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
