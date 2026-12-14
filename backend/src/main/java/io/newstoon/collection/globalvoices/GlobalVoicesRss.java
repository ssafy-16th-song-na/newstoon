package io.newstoon.collection.globalvoices;

import io.newstoon.persistence.Article;
import org.jsoup.Jsoup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static io.newstoon.collection.globalvoices.GlobalVoicesException.Reason.INVALID_RESPONSE;
import static org.springframework.util.xml.DomUtils.getChildElements;

final class GlobalVoicesRss {
    private static final Logger log = LoggerFactory.getLogger(GlobalVoicesRss.class);
    private static final String DC = "http://purl.org/dc/elements/1.1/";
    private static final String CONTENT = "http://purl.org/rss/1.0/modules/content/";
    private static final DateTimeFormatter PUB_DATE = DateTimeFormatter.RFC_1123_DATE_TIME
            .withResolverStyle(ResolverStyle.STRICT);

    private GlobalVoicesRss() { }

    static List<Article> parse(byte[] xml) {
        Element root = readRoot(xml);
        if (!"rss".equals(root.getTagName()) || root.getNamespaceURI() != null) {
            throw invalid("rss");
        }
        Element channel = children(root, null, "channel").findFirst().orElseThrow(() -> invalid("channel"));
        if (!"Global Voices".equals(field(channel, null, "title"))) {
            throw invalid("channel/title");
        }
        String language = field(channel, null, "language");
        if (!language.isEmpty() && !language.matches("(?i)en(-[a-z]+)*")) {
            throw invalid("language");
        }

        var items = children(channel, null, "item").toList();
        var articles = new ArrayList<Article>();
        for (int i = 0; i < items.size(); i++) {
            try {
                articles.add(toArticle(items.get(i)));
            } catch (GlobalVoicesException e) {
                log.warn("Global Voices RSS에서 {}번째 기사를 제외합니다. {}", i + 1, e.getMessage());
            }
        }
        if (!items.isEmpty() && articles.isEmpty()) {
            throw invalid("item");
        }
        return List.copyOf(articles);
    }

    private static Article toArticle(Element item) {
        String link = required(item, null, "link");
        validateLink(link);
        String guid = field(item, null, "guid");
        String authors = children(item, DC, "creator")
                .map(Element::getTextContent).map(String::strip)
                .filter(name -> !name.isBlank()).collect(Collectors.joining(", "));
        if (authors.isEmpty()) {
            throw invalid("dc:creator");
        }
        LocalDate published;
        try {
            published = OffsetDateTime.parse(required(item, null, "pubDate"), PUB_DATE).toLocalDate();
        } catch (DateTimeParseException e) {
            throw invalid("pubDate");
        }

        // 제휴·전재 기사가 섞여 있으므로 이용 조건 판정 전에는 라이선스를 확정하지 않는다.
        return new Article("GLOBAL_VOICES", guid.isBlank() ? link : guid, null, "EN",
                required(item, null, "title"), bodyText(item), "Global Voices", authors,
                published, link, null, null);
    }

    private static void validateLink(String link) {
        URI uri;
        try {
            uri = URI.create(link);
        } catch (IllegalArgumentException e) {
            throw invalid("link");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !"globalvoices.org".equalsIgnoreCase(uri.getHost())
                || uri.getUserInfo() != null || uri.getPort() != -1 || uri.normalize().getPath().length() <= 1) {
            throw invalid("link");
        }
    }

    private static String bodyText(Element item) {
        var body = Jsoup.parseBodyFragment(required(item, CONTENT, "encoded")).body();
        body.select(".originally-published, .gv-rss-footer, .text-credits-container, .tagline, "
                + "figure, figcaption, .wp-caption, .wp-caption-text, img, video, audio, iframe, script, style, noscript")
                .remove();
        String text = body.text();
        if (text.isBlank()) {
            throw invalid("content:encoded");
        }
        return text;
    }

    private static String required(Element parent, String namespace, String name) {
        String value = field(parent, namespace, name);
        if (value.isBlank()) {
            throw invalid(name);
        }
        return value;
    }

    private static String field(Element parent, String namespace, String name) {
        return children(parent, namespace, name).findFirst().map(Element::getTextContent)
                .orElse("").strip();
    }

    private static Stream<Element> children(Element parent, String namespace, String name) {
        return getChildElements(parent).stream()
                .filter(e -> name.equals(e.getLocalName()) && Objects.equals(namespace, e.getNamespaceURI()));
    }

    private static Element readRoot(byte[] xml) {
        try {
            var factory = DocumentBuilderFactory.newDefaultNSInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new DefaultHandler());
            return builder.parse(new ByteArrayInputStream(xml)).getDocumentElement();
        } catch (SAXException | IOException e) {
            throw invalid("XML");
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException("Global Voices XML 파서를 초기화할 수 없습니다.", e);
        }
    }

    private static GlobalVoicesException invalid(String name) {
        return new GlobalVoicesException(INVALID_RESPONSE, "Global Voices RSS의 " + name + " 형식이 잘못됐습니다.");
    }
}
