package io.newstoon.image;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/** 공유 DB를 읽는 개발 PC 전용. EC2 백엔드의 공개 이미지 API만 사용한다. */
final class PublishedPanels {
    private final URI origin;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private final Map<URI, Long> complete = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<URI, Long> eldest) {
            return size() > 256;
        }
    };

    PublishedPanels(String value) {
        origin = URI.create(value);
        boolean loopback = "http".equals(origin.getScheme()) && "127.0.0.1".equals(origin.getHost());
        if (origin.getHost() == null || (!"https".equals(origin.getScheme()) && !loopback)
                || origin.getUserInfo() != null || origin.getQuery() != null || origin.getFragment() != null
                || !(origin.getPath().isEmpty() || origin.getPath().equals("/"))) {
            throw new IllegalArgumentException("NEWSTOON_MEDIA_ORIGIN에는 HTTPS 원본 서버 주소만 지정하세요.");
        }
    }

    private URI url(String id, String name, boolean variant) throws IOException {
        if (!id.matches("[A-Za-z0-9_-]{1,128}") || !name.matches("0[1-4]\\.jpg")) throw new IOException();
        return origin.resolve("/images/" + (variant ? "variants/" : "toons/") + id + "/" + name);
    }

    // 원본 서버는 첫 컷을 요청해도 네 컷이 모두 정상이어야 응답한다.
    boolean available(String id, boolean variant) throws IOException {
        var uri = url(id, "01.jpg", variant);
        synchronized (complete) {
            var checked = complete.get(uri);
            if (checked != null && System.nanoTime() - checked < Duration.ofSeconds(30).toNanos()) return true;
        }
        var response = send(HttpRequest.newBuilder(uri).method("HEAD", HttpRequest.BodyPublishers.noBody()),
                HttpResponse.BodyHandlers.discarding());
        if (response.statusCode() == 404 || (variant && response.statusCode() == 409)) return false;
        if (!jpeg(response.statusCode(), response.headers())) throw new IOException("원격 컷 조회 실패");
        synchronized (complete) {
            complete.put(uri, System.nanoTime());
        }
        return true;
    }

    byte[] fetch(String id, String name, boolean variant) throws IOException {
        var uri = url(id, name, variant);
        HttpResponse<byte[]> response = send(HttpRequest.newBuilder(uri).GET(), info -> {
            var size = info.headers().firstValueAsLong("Content-Length").orElse(-1);
            if (jpeg(info.statusCode(), info.headers()) && size > 0 && size <= PanelCodec.MAX_BYTES) {
                return HttpResponse.BodySubscribers.ofByteArray();
            }
            return HttpResponse.BodySubscribers.replacing(null);
        });
        var bytes = response.body();
        if (bytes == null) {
            synchronized (complete) {
                complete.remove(url(id, "01.jpg", variant));
            }
            throw new IOException("원격 컷을 읽을 수 없습니다.");
        }
        PanelCodec.validate(bytes, name.charAt(1) - '0');
        return bytes;
    }

    private static boolean jpeg(int status, java.net.http.HttpHeaders headers) {
        return status == 200 && "image/jpeg".equalsIgnoreCase(headers.firstValue("Content-Type").orElse(""));
    }

    private <T> HttpResponse<T> send(HttpRequest.Builder request, HttpResponse.BodyHandler<T> handler) throws IOException {
        try {
            return client.send(request.timeout(Duration.ofSeconds(8)).build(), handler);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }
}
