package io.newstoon.collection.policy;

import io.newstoon.collection.ArticleHttpClient;
import io.newstoon.persistence.Article;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriUtils;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

import static io.newstoon.collection.policy.PolicyBriefingException.Reason.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.time.format.DateTimeFormatter.BASIC_ISO_DATE;

@Component
public class PolicyBriefingClient {
    private static final URI ENDPOINT = URI.create(
            "https://apis.data.go.kr/1371000/policyNewsService2/policyNewsList2");

    private final String serviceKey;
    private final URI endpoint;
    private final Duration timeout;

    @Autowired
    public PolicyBriefingClient(@Value("${NEWSTOON_POLICY_SERVICE_KEY:}") String serviceKey) {
        this(serviceKey, ENDPOINT);
    }

    PolicyBriefingClient(String serviceKey, URI endpoint) {
        this(serviceKey, endpoint, Duration.ofSeconds(20));
    }

    PolicyBriefingClient(String serviceKey, URI endpoint, Duration timeout) {
        this.timeout = timeout;
        this.serviceKey = serviceKey;
        this.endpoint = endpoint;
    }

    public List<Article> fetch(LocalDate date) {
        String day = date.format(BASIC_ISO_DATE);
        URI uri = URI.create(endpoint + "?startDate=" + day + "&endDate=" + day + "&serviceKey=" + encodedKey());
        var response = send(uri);
        if (response.statusCode() != 200) {
            throw new PolicyBriefingException(API_ERROR, "정책뉴스 HTTP 오류 " + response.statusCode());
        }
        return PolicyBriefingXml.parse(response.body());
    }

    private HttpResponse<byte[]> send(URI uri) {
        try {
            return ArticleHttpClient.get(uri, timeout);
        } catch (TimeoutException e) {
            throw new PolicyBriefingException(REQUEST_FAILED, "정책뉴스 응답 시간이 초과됐습니다.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PolicyBriefingException(REQUEST_FAILED, "정책뉴스 요청이 중단됐습니다.");
        } catch (ExecutionException e) {
            // 요청 URL에 인증키가 있어 원본 예외나 응답 본문을 로그로 전달하지 않는다.
            throw new PolicyBriefingException(REQUEST_FAILED, "정책뉴스 서버와 통신할 수 없습니다.");
        }
    }

    private String encodedKey() {
        if (serviceKey == null || serviceKey.isBlank()) {
            throw new PolicyBriefingException(MISSING_KEY, "NEWSTOON_POLICY_SERVICE_KEY가 필요합니다.");
        }
        try {
            // 포털의 인코딩 키와 원문 키를 모두 지원한다. 원문의 +는 공백으로 바꾸지 않는다.
            return URLEncoder.encode(UriUtils.decode(serviceKey.strip(), UTF_8), UTF_8);
        } catch (IllegalArgumentException e) {
            throw new PolicyBriefingException(INVALID_KEY, "정책뉴스 인증키의 인코딩을 확인하세요.");
        }
    }
}
