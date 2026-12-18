package io.newstoon.feed;

import io.newstoon.image.PanelStore;
import io.newstoon.storyboard.StoryboardContract;
import io.newstoon.storyboard.StoryboardDocument;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/** 별도로 기동한 로컬 처리기만 사용한다. 요청 본문에서 주소, 인증 정보나 실행 모드를 받지 않는다. */
@Component
final class LocalVariantProcessor {
    private static final int MAX_RESPONSE = 10 * 1024 * 1024;
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private final StoryboardContract contract;
    private final int port;

    LocalVariantProcessor(StoryboardContract contract, @Value("${NEWSTOON_VARIANT_LOCAL_PORT:0}") int port) {
        this.contract = contract;
        this.port = port;
    }

    boolean configured() {
        return port > 0 && port <= 65535;
    }

    record Result(StoryboardDocument document, List<byte[]> images) { }

    Result generate(StoryboardDocument.Request request, String version) {
        if (!configured()) throw VariantException.unavailable();
        var body = JSON.writeValueAsBytes(Map.of("request", request, "promptVersion", version));
        try {
            var result = JSON.readTree(send(body));
            if (!"LOCAL".equals(result.path("generationSource").asString(""))
                    || !version.equals(result.path("promptVersion").asString(""))
                    || !result.path("images").isArray() || result.get("images").size() != 4) {
                throw VariantException.failed();
            }
            // 모델이 반환한 출처나 프리셋으로 서버 요청을 교체하지 않는다.
            var document = contract.parse(request, JSON.writeValueAsString(result.path("storyboard")));
            var images = new ArrayList<byte[]>(4);
            for (var image : result.get("images")) {
                if (!image.isString() || image.asString().length() > PanelStore.MAX_PANEL_BYTES * 4 / 3) {
                    throw VariantException.failed();
                }
                images.add(Base64.getDecoder().decode(image.asString()));
            }
            return new Result(document, images);
        } catch (IOException | JacksonException | IllegalArgumentException e) {
            throw VariantException.failed();
        }
    }

    private byte[] send(byte[] body) throws IOException {
        var uri = URI.create("http://127.0.0.1:" + port + "/variants");
        var connection = (HttpURLConnection) uri.toURL().openConnection(Proxy.NO_PROXY);
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(2000);
            connection.setReadTimeout(60000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(body.length);
            connection.setRequestProperty("Content-Type", "application/json");
            try (var out = connection.getOutputStream()) {
                out.write(body);
            }
            int status = connection.getResponseCode();
            if (status == 422 || status == 409) throw VariantException.unavailable();
            if (status != 200) throw VariantException.failed();
            try (var in = connection.getInputStream()) {
                byte[] bytes = in.readNBytes(MAX_RESPONSE + 1);
                if (bytes.length > MAX_RESPONSE) throw VariantException.failed();
                return bytes;
            }
        } finally {
            connection.disconnect();
        }
    }
}
