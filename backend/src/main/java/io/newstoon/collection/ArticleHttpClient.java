package io.newstoon.collection;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class ArticleHttpClient {
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private ArticleHttpClient() { }

    public static HttpResponse<byte[]> get(URI uri, Duration timeout)
            throws InterruptedException, ExecutionException, TimeoutException {
        var request = HttpRequest.newBuilder(uri).GET().build();
        // Java 21의 요청 타임아웃은 헤더 수신 후 본문이 멈추는 경우를 처리하지 못한다.
        var pending = CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray());
        try {
            return pending.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException | InterruptedException e) {
            pending.cancel(true);
            throw e;
        }
    }
}
