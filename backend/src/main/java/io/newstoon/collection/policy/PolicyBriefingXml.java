package io.newstoon.collection.policy;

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
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;

import static io.newstoon.collection.policy.PolicyBriefingException.Reason.API_ERROR;
import static io.newstoon.collection.policy.PolicyBriefingException.Reason.INVALID_RESPONSE;
import static org.springframework.util.xml.DomUtils.*;

final class PolicyBriefingXml {
    private static final Logger log = LoggerFactory.getLogger(PolicyBriefingXml.class);
    private static final DateTimeFormatter APPROVAL = DateTimeFormatter
            .ofPattern("MM/dd/uuuu HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);

    private PolicyBriefingXml() { }

    static List<Article> parse(byte[] xml) {
        Element root = readRoot(xml);
        if ("OpenAPI_ServiceResponse".equals(root.getTagName())) {
            throw new PolicyBriefingException(API_ERROR, "공공데이터포털에서 요청을 거부했습니다.");
        }
        Element header = getChildElementByTagName(root, "header");
        if (!"response".equals(root.getTagName()) || header == null) {
            throw invalid("header");
        }
        String code = required(header, "resultCode");
        if (!code.equals("0") && !code.equals("00")) {
            throw new PolicyBriefingException(API_ERROR, "정책뉴스 API가 오류를 반환했습니다.");
        }
        Element body = getChildElementByTagName(root, "body");
        if (body == null) {
            throw invalid("body");
        }
        var items = getChildElementsByTagName(body, "NewsItem");
        if (items.isEmpty() && (!getChildElements(body).isEmpty() || !body.getTextContent().isBlank())) {
            throw invalid("NewsItem");
        }
        return items.stream()
                .filter(PolicyBriefingXml::allowsAdaptation)
                .map(PolicyBriefingXml::toArticle)
                .toList();
    }

    private static boolean allowsAdaptation(Element item) {
        if ("1".equals(field(item, "KoglType"))) {
            return true;
        }
        // 제1유형 이외의 원문은 Article을 만들기 전에 제외하므로 여기서 사유를 남긴다.
        String id = field(item, "NewsItemId");
        log.info("기사 생성 제외 provider=POLICY_BRIEFING key={} reason=UNVERIFIED_LICENSE",
                id.matches("[0-9]+") ? id : "unknown");
        return false;
    }

    private static Article toArticle(Element item) {
        String id = required(item, "NewsItemId");
        String revision = required(item, "ModifyId");
        if (!id.matches("[0-9]+") || !revision.matches("[1-9][0-9]*")) {
            throw invalid("NewsItemId / ModifyId");
        }
        String url = required(item, "OriginalUrl");
        String original = "https://www.korea.kr/news/policyNewsView.do?newsId=" + id;
        if (!url.equals(original) && !url.startsWith(original + "&")) {
            throw invalid("OriginalUrl");
        }
        String agency = field(item, "MinisterCode");
        LocalDate published;
        try {
            published = LocalDate.parse(required(item, "ApproveDate"), APPROVAL);
        } catch (DateTimeParseException e) {
            throw invalid("ApproveDate");
        }
        return new Article("POLICY_BRIEFING", id, revision, "KO", required(item, "Title"),
                bodyText(item), agency.isBlank() ? "대한민국 정책브리핑" : agency, null, published,
                url, "KOGL_1", "https://www.kogl.or.kr/info/licenseType1.do");
    }

    private static String bodyText(Element item) {
        String contents = required(item, "DataContents");
        return switch (required(item, "ContentsType")) {
            case "T" -> contents;
            case "H" -> {
                var body = Jsoup.parseBodyFragment(contents).body();
                body.select("figure, figcaption, img, video, audio, iframe, script, style, noscript").remove();
                String text = body.text();
                if (text.isBlank()) {
                    throw invalid("DataContents");
                }
                yield text;
            }
            default -> throw invalid("ContentsType");
        };
    }

    private static String required(Element element, String name) {
        String value = field(element, name);
        if (value.isBlank()) {
            throw invalid(name);
        }
        return value;
    }

    private static String field(Element element, String name) {
        String value = getChildElementValueByTagName(element, name);
        return value == null ? "" : value.strip();
    }

    private static Element readRoot(byte[] xml) {
        try {
            var factory = DocumentBuilderFactory.newDefaultInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new DefaultHandler());
            return builder.parse(new ByteArrayInputStream(xml)).getDocumentElement();
        } catch (SAXException | IOException e) {
            throw invalid("XML");
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException("정책뉴스 XML 파서를 초기화할 수 없습니다.", e);
        }
    }

    private static PolicyBriefingException invalid(String name) {
        return new PolicyBriefingException(INVALID_RESPONSE, "정책뉴스 응답의 " + name + " 형식이 잘못됐습니다.");
    }
}
