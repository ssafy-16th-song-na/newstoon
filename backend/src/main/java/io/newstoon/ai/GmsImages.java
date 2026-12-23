package io.newstoon.ai;

import io.newstoon.image.PanelException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

import static io.newstoon.ai.AiUsage.*;
import static io.newstoon.image.PanelException.Reason.*;

/** 한 번 승인된 생성 실행에서만 사용하는 본편 이미지 전송기. */
public final class GmsImages {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY).build();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).version(HttpClient.Version.HTTP_1_1).build();
    private static final int RESPONSE_LIMIT = 18 * 1024 * 1024;

    private final AiSettings.Endpoint endpoint;
    private final GenerationPolicy.Run run;
    private final ArticleRef article;
    private final String size;
    private final String quality;
    private int nextCut;

    GmsImages(GenerationPolicy.Run run, ArticleRef article, String size, String quality) {
        this(run, article, size, quality, 0);
    }

    GmsImages(GenerationPolicy.Run run, ArticleRef article, String size, String quality, int completed) {
        if (completed < 0 || completed > 4) throw new IllegalArgumentException();
        this.nextCut = completed + 1;
        this.run = run;
        this.endpoint = run.image().endpoint();
        this.article = article;
        this.size = size;
        this.quality = quality;
    }

    public byte[] generate(int cut, String prompt, Function<byte[], byte[]> normalize) {
        return generate(cut, prompt, null, normalize);
    }

    public synchronized byte[] generate(int cut, String prompt, byte[] reference, Function<byte[], byte[]> normalize) {
        if (cut < 1 || cut > 4 || cut != nextCut) {
            throw new AiException(AiException.Reason.LIMIT_EXCEEDED, "허용된 다음 컷만 생성할 수 있습니다.");
        }
        // 검증까지 성공해야 다음 컷을 허용한다. 오류나 시간 초과 뒤에는 이 전송기를 재사용할 수 없다.
        nextCut = 0;
        var request = prepare(prompt, cut, reference);
        var call = new Call(AiSettings.Purpose.IMAGE, endpoint.model(), cut, size, quality);
        var attempt = Attempt.create(run.generation(), article, call);
        run.begin(attempt);

        var outcome = Outcome.REQUEST_FAILED;
        var reading = Reading.unknown();
        byte[] panel;
        try {
            var response = send(request, cut);
            outcome = Outcome.INVALID_RESPONSE;
            var json = JSON.readTree(response);
            var data = json.path("data");
            var tokens = json.path("usage");
            reading = new Reading(json.path("model").asString(null), count(tokens, "input_tokens"),
                    count(tokens, "output_tokens"), count(tokens, "total_tokens"), data.isArray() ? data.size() : null);
            // 외부 URL을 따라가지 않고 응답의 인라인 이미지 한 장만 받는다.
            if (!data.isArray() || data.size() != 1 || !data.path(0).path("b64_json").isString()) {
                throw new PanelException(INVALID_RESPONSE, cut);
            }
            panel = normalize.apply(Base64.getDecoder().decode(data.path(0).path("b64_json").asString()));
            outcome = Outcome.SUCCESS;
        } catch (JacksonException | IllegalArgumentException e) {
            throw new PanelException(INVALID_RESPONSE, cut);
        } finally {
            run.finish(attempt, outcome, reading);
        }
        nextCut = cut + 1;
        return panel;
    }

    private HttpRequest prepare(String prompt, int cut, byte[] reference) {
        try {
            var request = HttpRequest.newBuilder().header("Authorization", "Bearer " + endpoint.apiKey())
                    .timeout(endpoint.timeout());
            if (reference != null) {
                String boundary = "newstoon-" + UUID.randomUUID();
                var fields = Map.of("model", endpoint.model(), "prompt", prompt, "quality", quality,
                        "size", size, "n", "1");
                var header = new StringBuilder();
                fields.forEach((key, value) -> header.append("--").append(boundary)
                        .append("\r\nContent-Disposition: form-data; name=\"").append(key)
                        .append("\"\r\n\r\n").append(value).append("\r\n"));
                header.append("--").append(boundary)
                        .append("\r\nContent-Disposition: form-data; name=\"image\"; filename=\"reference.png\"")
                        .append("\r\nContent-Type: image/png\r\n\r\n");
                return request.uri(URI.create(endpoint.baseUrl() + "/images/edits"))
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.concat(
                                HttpRequest.BodyPublishers.ofString(header.toString(), StandardCharsets.UTF_8),
                                HttpRequest.BodyPublishers.ofByteArray(reference),
                                HttpRequest.BodyPublishers.ofString("\r\n--" + boundary + "--\r\n"))).build();
            }
            byte[] body = JSON.writeValueAsBytes(Map.of("model", endpoint.model(), "prompt", prompt,
                    "size", size, "quality", quality, "n", 1));
            return request.uri(URI.create(endpoint.baseUrl() + "/images/generations"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
        } catch (IllegalArgumentException e) {
            throw new PanelException(REQUEST_FAILED, cut);
        }
    }

    private static Integer count(JsonNode tokens, String name) {
        var value = tokens.path(name);
        return value.isIntegralNumber() && value.canConvertToInt() ? value.asInt() : null;
    }

    private byte[] send(HttpRequest request, int cut) {
        var body = new ByteArrayOutputStream();
        var pending = HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofByteArrayConsumer(chunk ->
                chunk.ifPresent(bytes -> {
                    if (bytes.length > RESPONSE_LIMIT - body.size()) {
                        throw new PanelException(INVALID_RESPONSE, cut);
                    }
                    body.writeBytes(bytes);
                })));
        try {
            var response = pending.get(endpoint.timeout().toMillis(), TimeUnit.MILLISECONDS);
            if (response.statusCode() != 200) {
                throw new PanelException(REQUEST_FAILED, cut);
            }
            return body.toByteArray();
        } catch (InterruptedException e) {
            pending.cancel(true);
            Thread.currentThread().interrupt();
            throw new PanelException(REQUEST_FAILED, cut);
        } catch (ExecutionException | TimeoutException e) {
            pending.cancel(true);
            throw new PanelException(REQUEST_FAILED, cut);
        }
    }
}
