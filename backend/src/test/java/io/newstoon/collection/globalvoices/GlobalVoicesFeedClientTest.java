package io.newstoon.collection.globalvoices;

import com.sun.net.httpserver.HttpServer;
import io.newstoon.persistence.Article;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Objects;

import static io.newstoon.collection.globalvoices.GlobalVoicesException.Reason.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class GlobalVoicesFeedClientTest {
    private static final String LINK = "https://globalvoices.org/2026/12/14/sample/";
    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void mapsTheFullBodyAndKeepsAttributionWithoutAssumingALicense() throws IOException {
        var articles = client(200, sample()).fetch();
        assertEquals(1, articles.size());
        assertEquals(new Article("GLOBAL_VOICES", "urn:sample:42", null, "EN", "Rivers & cities",
                "Water & cities. Republished under a content partnership agreement.",
                "Global Voices", "Ana Díaz", LocalDate.of(2026, 12, 14), LINK, null, null), articles.getFirst());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "<guid>   </guid>"})
    void fallsBackToTheArticleLinkWhenGuidIsMissingOrBlank(String replacement) throws IOException {
        String rss = sample().replaceFirst("<guid.*?</guid>", replacement);
        assertEquals(LINK, parseOne(rss).sourceArticleKey());
    }

    @Test
    void resolvesNamespacesByUriAndPreservesCoauthors() throws IOException {
        String rss = sample().replace("</dc:creator>", "</dc:creator><dc:creator>Sam</dc:creator>")
                .replace("xmlns:dc=", "xmlns:by=").replace("dc:creator", "by:creator")
                .replace("xmlns:content=", "xmlns:html=").replace("content:encoded", "html:encoded");
        assertEquals("Ana Díaz, Sam", parseOne(rss).author());
    }

    @ParameterizedTest
    @ValueSource(strings = {"title", "link", "dc:creator", "pubDate", "content:encoded"})
    void rejectsMissingArticleFieldsEvenWhenChannelMetadataAndPreviewExist(String field) throws IOException {
        String xml = sample();
        int start = xml.indexOf("<item>");
        String item = xml.substring(start).replaceFirst("(?s)<" + field + ">.*?</" + field + ">", "");
        assertInvalid(xml.substring(0, start) + item);
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://globalvoices.org/", "https://globalvoices.org.example/story/",
            "https://foreign@globalvoices.org/story/", "not a link"})
    void rejectsNonArticleLinks(String url) throws IOException {
        assertInvalid(sample().replace(LINK, url));
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://purl.org/dc/elements/1.1/", "http://purl.org/rss/1.0/modules/content/"})
    void rejectsLookalikeFieldsFromOtherNamespaces(String namespace) throws IOException {
        assertInvalid(sample().replace(namespace, "urn:other"));
    }

    @Test
    void rejectsEmptyBodyAfterRemovingMedia() throws IOException {
        assertInvalid(sample().replaceFirst("(?s)<content:encoded>.*?</content:encoded>",
                "<content:encoded><![CDATA[<figure>Caption</figure><img src='photo.jpg'>]]></content:encoded>"));
    }

    @Test
    void keepsValidNeighborsButDoesNotReportAllInvalidItemsAsAnEmptyFeed() throws IOException {
        String bad = sample().replace("14 Dec", "32 Dec");
        assertInvalid(bad);
        String badItem = bad.substring(bad.indexOf("<item>"), bad.indexOf("</item>") + "</item>".length());
        String mixed = sample().replace("<item>", badItem + "<item>").replace("</channel>", badItem + "</channel>");
        assertEquals("urn:sample:42", parseOne(mixed).sourceArticleKey());
    }

    @Test
    void acceptsAnEmptyChannel() throws IOException {
        String empty = sample().replaceFirst("(?s)<item>.*?</item>", "");
        assertTrue(GlobalVoicesRss.parse(empty.getBytes(UTF_8)).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"<rss>", "<html/>", "<rss/>", "<rss><channel><error/></channel></rss>",
            "<rss><channel><title>Other</title><language>en</language></channel></rss>",
            "<rss><channel><title>Global Voices</title><language>es</language></channel></rss>",
            "<!DOCTYPE rss><rss><channel><title>Global Voices</title></channel></rss>"})
    void rejectsInvalidOrUnexpectedFeeds(String xml) {
        assertInvalid(xml);
    }

    @Test
    void reportsHttpErrorsWithoutEchoingTheResponse() throws IOException {
        var client = client(503, "internal details");
        var failure = assertThrows(GlobalVoicesException.class, client::fetch);
        assertEquals(HTTP_ERROR, failure.reason());
        assertTrue(failure.getMessage().contains("503"));
        assertFalse(failure.getMessage().contains("internal details"));
    }

    private static Article parseOne(String xml) {
        var articles = GlobalVoicesRss.parse(xml.getBytes(UTF_8));
        assertEquals(1, articles.size());
        return articles.getFirst();
    }

    private static void assertInvalid(String xml) {
        var failure = assertThrows(GlobalVoicesException.class, () -> GlobalVoicesRss.parse(xml.getBytes(UTF_8)));
        assertEquals(INVALID_RESPONSE, failure.reason());
    }

    private GlobalVoicesFeedClient client(int status, String xml) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/feed/", exchange -> {
            try (exchange) {
                byte[] body = xml.getBytes(UTF_8);
                exchange.sendResponseHeaders(status, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        URI endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/feed/");
        return new GlobalVoicesFeedClient(endpoint, Duration.ofSeconds(5));
    }

    private static String sample() throws IOException {
        try (var input = GlobalVoicesFeedClientTest.class.getResourceAsStream("/globalvoices/feed.xml")) {
            return new String(Objects.requireNonNull(input).readAllBytes(), UTF_8);
        }
    }
}
