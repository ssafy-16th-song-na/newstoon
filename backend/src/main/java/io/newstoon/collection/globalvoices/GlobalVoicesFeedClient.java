package io.newstoon.collection.globalvoices;

import io.newstoon.collection.ArticleHttpClient;
import io.newstoon.persistence.Article;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

import static io.newstoon.collection.globalvoices.GlobalVoicesException.Reason.HTTP_ERROR;
import static io.newstoon.collection.globalvoices.GlobalVoicesException.Reason.REQUEST_FAILED;

@Component
public class GlobalVoicesFeedClient {
    private final URI endpoint;
    private final Duration timeout;

    public GlobalVoicesFeedClient() {
        this(URI.create("https://globalvoices.org/feed/"), Duration.ofSeconds(20));
    }

    GlobalVoicesFeedClient(URI endpoint, Duration timeout) {
        this.endpoint = endpoint;
        this.timeout = timeout;
    }

    public List<Article> fetch() {
        try {
            var response = ArticleHttpClient.get(endpoint, timeout);
            if (response.statusCode() != 200) {
                throw new GlobalVoicesException(HTTP_ERROR, "Global Voices HTTP 오류 " + response.statusCode());
            }
            return GlobalVoicesRss.parse(response.body());
        } catch (TimeoutException e) {
            throw new GlobalVoicesException(REQUEST_FAILED, "Global Voices 응답 시간이 초과됐습니다.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GlobalVoicesException(REQUEST_FAILED, "Global Voices 요청이 중단됐습니다.");
        } catch (ExecutionException e) {
            throw new GlobalVoicesException(REQUEST_FAILED, "Global Voices 서버와 통신할 수 없습니다.");
        }
    }
}
