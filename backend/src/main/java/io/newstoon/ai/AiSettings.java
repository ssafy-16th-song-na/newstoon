package io.newstoon.ai;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import static io.newstoon.ai.AiException.Reason.*;

@Component
public final class AiSettings {
    public enum Purpose { STORYBOARD, CHAT, IMAGE, EMBEDDING }
    public enum Provider { OPENAI, OPENAI_COMPATIBLE }
    enum OutputParameter { MAX_COMPLETION_TOKENS, MAX_TOKENS }

    private static final String OPENAI_URL = "https://api.openai.com/v1";
    private final Environment environment;

    public AiSettings(Environment environment) {
        this.environment = environment;
    }

    public record Endpoint(Provider provider, String model, String baseUrl,
                           @JsonIgnore String apiKey, Duration timeout) {
        @Override
        public String toString() {
            return "Endpoint[provider=" + provider + ", timeout=" + timeout + "]";
        }
    }

    record Text(Endpoint endpoint, TokenBudget input, int maxOutputTokens, OutputParameter outputParameter) { }

    public record Image(Endpoint endpoint, int maxImages, Set<String> sizes, Set<String> qualities) {
        public void checkRequest(int count, String size, String quality) {
            if (count < 1 || count > maxImages || size == null || !sizes.contains(size)
                    || quality == null || !qualities.contains(quality)) {
                throw new AiException(UNSUPPORTED_OPTION, "이미지 장수, 크기 또는 품질을 지원하지 않습니다.");
            }
        }
    }

    public record Embedding(Endpoint endpoint, TokenBudget input, int maxBatchSize) {
        public void checkRequest(List<String> paragraphs) {
            if (paragraphs.isEmpty() || paragraphs.size() > maxBatchSize) {
                throw new AiException(UNSUPPORTED_OPTION, "임베딩 요청의 문단 수가 허용 범위를 벗어났습니다.");
            }
            for (String paragraph : paragraphs) {
                if (paragraph == null || paragraph.isBlank()) {
                    throw new AiException(UNSUPPORTED_OPTION, "빈 문단은 임베딩할 수 없습니다.");
                }
                input.checkText(paragraph);
            }
        }
    }

    // 설정을 용도별 사용 시점에 읽어 다른 기능의 미설정·오입력이 기동을 막지 않도록 한다.
    Text text(Purpose purpose) {
        if (purpose != Purpose.STORYBOARD && purpose != Purpose.CHAT) {
            throw new AiException(UNSUPPORTED_OPTION, "텍스트 요청을 지원하지 않는 용도입니다.");
        }
        var config = new Config(purpose);
        Endpoint endpoint = config.endpoint();
        config.reject("SIZES", "QUALITIES", "MAX_IMAGES", "MAX_BATCH_SIZE");
        int output = config.positive("MAX_OUTPUT_TOKENS", 2048);
        return new Text(endpoint, config.budget(endpoint, output), output,
                config.option("OUTPUT_PARAMETER", OutputParameter.MAX_COMPLETION_TOKENS));
    }

    Image image() {
        var config = new Config(Purpose.IMAGE);
        Endpoint endpoint = config.endpoint();
        config.reject("MAX_INPUT_TOKENS", "MAX_OUTPUT_TOKENS", "CONTEXT_WINDOW", "ENCODING",
                "OUTPUT_PARAMETER", "MAX_BATCH_SIZE");
        return new Image(endpoint, config.positive("MAX_IMAGES", 1), config.allowed("SIZES"),
                config.allowed("QUALITIES"));
    }

    Embedding embedding() {
        var config = new Config(Purpose.EMBEDDING);
        Endpoint endpoint = config.endpoint();
        config.reject("MAX_OUTPUT_TOKENS", "OUTPUT_PARAMETER", "SIZES", "QUALITIES", "MAX_IMAGES");
        return new Embedding(endpoint, config.budget(endpoint, 0), config.positive("MAX_BATCH_SIZE", 1));
    }

    void checkGmsAccess() {
        if (!"true".equalsIgnoreCase(read("NEWSTOON_GMS_ENABLED", ""))) {
            throw new AiException(GMS_DISABLED, "서버에서 GMS 시연을 허용하지 않았습니다.");
        }
        if (!"1".equals(read("NEWSTOON_GMS_MAX_ARTICLES", ""))
                || !"4".equals(read("NEWSTOON_GMS_MAX_IMAGES", ""))) {
            throw new AiException(INVALID_RUN_LIMIT, "시연 실행 한도를 기사 1건, 본편 4장으로 지정하세요.");
        }
        // GMS 이미지의 최대 차감액과 팀 잔액을 검증할 수 있을 때까지 금액 제한 실행은 허용하지 않는다.
        if (!read("NEWSTOON_GMS_CREDIT_CAP", "").isEmpty()) {
            throw new AiException(CREDIT_UNVERIFIED, "팀 잔액과 실행 최대 차감액을 확인할 수 없습니다.");
        }
    }

    private String read(String name, String fallback) {
        try {
            return environment.getProperty(name, fallback).strip();
        } catch (IllegalArgumentException e) {
            throw new AiException(INVALID_CONFIGURATION, name + " 설정을 확인하세요.");
        }
    }

    private final class Config {
        private final String prefix;

        Config(Purpose purpose) {
            prefix = "NEWSTOON_" + purpose.name() + "_";
        }

        String value(String name, String fallback) {
            return read(prefix + name, fallback);
        }

        Endpoint endpoint() {
            String key = value("API_KEY", "");
            String model = value("MODEL", "");
            if (key.isBlank() || model.isBlank()) {
                throw new AiException(MODEL_NOT_CONFIGURED, prefix + "API_KEY 및 모델 설정이 필요합니다.");
            }
            String url = value("BASE_URL", OPENAI_URL);
            Provider provider = option("PROVIDER", OPENAI_URL.equals(url) ? Provider.OPENAI : Provider.OPENAI_COMPATIBLE);
            if ((provider == Provider.OPENAI && !OPENAI_URL.equals(url))
                    || (provider == Provider.OPENAI_COMPATIBLE && !environment.containsProperty(prefix + "BASE_URL"))) {
                throw invalid("BASE_URL");
            }
            URI uri;
            try {
                uri = URI.create(url);
            } catch (IllegalArgumentException e) {
                throw invalid("BASE_URL");
            }
            boolean secure = "https".equalsIgnoreCase(uri.getScheme());
            boolean local = "http".equalsIgnoreCase(uri.getScheme())
                    && ("127.0.0.1".equals(uri.getHost()) || "localhost".equalsIgnoreCase(uri.getHost())
                    || "[::1]".equals(uri.getHost()));
            if (uri.getHost() == null || uri.getPort() == 0 || uri.getPort() > 65535
                    || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                    || uri.getRawFragment() != null || (!secure && !local)) {
                throw invalid("BASE_URL");
            }
            return new Endpoint(provider, model, url, key, Duration.ofSeconds(positive("TIMEOUT_SECONDS", 60)));
        }

        TokenBudget budget(Endpoint endpoint, int output) {
            return TokenBudget.forModel(endpoint.model(), value("ENCODING", "AUTO"),
                    positive("MAX_INPUT_TOKENS", output == 0 ? 8191 : 16384),
                    positive("CONTEXT_WINDOW", Integer.MAX_VALUE), output);
        }

        void reject(String... names) {
            for (String name : names) {
                if (!value(name, "").isEmpty()) {
                    throw new AiException(UNSUPPORTED_OPTION, prefix + name + " 옵션을 지원하지 않습니다.");
                }
            }
        }

        int positive(String name, int fallback) {
            try {
                int n = Integer.parseInt(value(name, Integer.toString(fallback)));
                if (n > 0) {
                    return n;
                }
            } catch (NumberFormatException e) {
                throw invalid(name);
            }
            throw invalid(name);
        }

        <E extends Enum<E>> E option(String name, E fallback) {
            try {
                return Enum.valueOf(fallback.getDeclaringClass(), value(name, fallback.name()).toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new AiException(UNSUPPORTED_OPTION, prefix + name + " 설정을 지원하지 않습니다.");
            }
        }

        Set<String> allowed(String name) {
            var values = value(name, "").split(",", -1);
            var options = Arrays.stream(values).map(String::strip).collect(Collectors.toUnmodifiableSet());
            if (options.contains("")) {
                throw invalid(name);
            }
            return options;
        }

        AiException invalid(String name) {
            return new AiException(INVALID_CONFIGURATION, prefix + name + " 설정을 확인하세요.");
        }
    }
}
