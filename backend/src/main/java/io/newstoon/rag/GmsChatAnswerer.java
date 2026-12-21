package io.newstoon.rag;

import io.newstoon.ai.GmsChatClient;
import io.newstoon.rag.ArticleRetrieval.GmsContext;
import io.newstoon.rag.ChatService.Citation;
import io.newstoon.rag.ChatService.Reply;
import io.newstoon.rag.PassageIndex.Hit;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.regex.Pattern;

/** 현재 기사 본문과 검색된 근거 문단을 GMS LLM에 전달해 자연스러운 답변과 인용을 생성한다. */
@Component
final class GmsChatAnswerer {
    private static final int MAX_BODY_CHARS = 6000;
    private static final Pattern CITATION = Pattern.compile("\\[(\\d+)]");
    private static final String SYSTEM_PROMPT = """
            당신은 뉴스툰(NewsToon)의 기사 질의응답 도우미입니다.
            제공된 현재 기사 정보와 번호가 붙은 근거 자료([1], [2], ...)를 바탕으로 독자의 질문에 정확하고 간결한 한국어로 답하세요.

            규칙:
            1. 기사 본문이나 근거 자료에 답이 있으면 핵심만 이해하기 쉽게 정리해 답하세요.
            2. 번호가 붙은 근거 자료의 내용을 인용할 때는 해당 문장 끝에 반드시 원래 번호([1], [2] 등)를 붙이세요.
            3. 제공된 번호 범위 밖의 인용 번호는 절대 쓰지 마세요.
            4. 독자가 기사에 직접 나오지 않은 용어, 제도, 사건의 배경이나 상위 개념을 물으면 "기사에 직접 언급된 내용은 아니지만, 배경을 설명하면"처럼 기사 내용과 명확히 구분해 간결하게 설명할 수 있습니다. 일반 배경 설명에는 [번호] 인용을 붙이지 마세요.
            5. 기사와 근거 자료에 없는 구체적인 날짜, 시행일, 인원수, 금액, 통계, 인용 발언은 절대 추측하거나 지어내지 말고, 현재 기사 자료에서는 확인할 수 없다고 분명히 안내하세요.
            6. 마크다운 코드블록이나 불필요한 인사말 없이 답변 본문만 작성하세요.
            """;

    private final GmsChatClient client;

    GmsChatAnswerer(GmsChatClient client) {
        this.client = client;
    }

    Reply answer(long toonId, String question, GmsContext context) {
        var passages = context.passages();
        var prompt = buildUserPrompt(question.strip(), context);
        var raw = client.complete(List.of(new SystemMessage(SYSTEM_PROMPT), new UserMessage(prompt)));
        return formatReply(toonId, raw, passages);
    }

    static Reply formatReply(long toonId, String rawAnswer, List<Hit> candidates) {
        var matcher = CITATION.matcher(rawAnswer);
        var order = new LinkedHashMap<Integer, Integer>();
        var out = new StringBuilder();
        while (matcher.find()) {
            int original;
            try {
                original = Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException ignored) {
                matcher.appendReplacement(out, "");
                continue;
            }
            if (original >= 1 && original <= candidates.size()) {
                int assigned = order.computeIfAbsent(original, ignored -> order.size() + 1);
                matcher.appendReplacement(out, "[" + assigned + "]");
            } else {
                matcher.appendReplacement(out, "");
            }
        }
        matcher.appendTail(out);

        String cleaned = out.toString().replaceAll(" +([.,!?;:])", "$1").replaceAll(" {2,}", " ").strip();
        if (cleaned.isEmpty()) {
            throw GmsChatClient.emptyResponse();
        }

        var citations = new ArrayList<Citation>();
        for (var entry : order.entrySet()) {
            var hit = candidates.get(entry.getKey() - 1);
            var source = hit.source();
            citations.add(new Citation(entry.getValue(), hit.passageId(), hit.partNo(), hit.locator(),
                    source.kind(), source.title(), source.publisher(), source.url(), source.updatedOn()));
        }
        return new Reply(Long.toString(toonId), "ANSWERED", "GMS", cleaned, List.copyOf(citations));
    }

    private static String buildUserPrompt(String question, GmsContext context) {
        var article = context.article();
        var body = article.body() == null ? "" : article.body().strip();
        if (body.length() > MAX_BODY_CHARS) {
            body = body.substring(0, MAX_BODY_CHARS) + "...";
        }

        var sb = new StringBuilder();
        sb.append("[현재 기사 정보]\n");
        sb.append("- 뉴스툰 제목: ").append(article.toonTitle()).append('\n');
        sb.append("- 뉴스툰 요약: ").append(article.toonSummary()).append('\n');
        sb.append("- 원문 제목: ").append(article.articleTitle()).append('\n');
        sb.append("- 발행처: ").append(article.publisher()).append('\n');
        if (article.author() != null && !article.author().isBlank()) {
            sb.append("- 작성자: ").append(article.author()).append('\n');
        }
        sb.append("- 발행일: ").append(article.publishedDate()).append('\n');
        sb.append("- 원문 언어: ").append(article.sourceLang()).append("\n\n");
        sb.append("[기사 본문]\n").append(body).append("\n\n");

        sb.append("[연결된 근거 자료]\n");
        var passages = context.passages();
        if (passages.isEmpty()) {
            sb.append("없음\n");
        } else {
            for (int i = 0; i < passages.size(); i++) {
                var hit = passages.get(i);
                var source = hit.source();
                sb.append('[').append(i + 1).append("] ")
                        .append(source.kind() == ArticleEvidence.Kind.ARTICLE ? "원문" : "추가 자료")
                        .append(" | ").append(source.publisher())
                        .append(" | ").append(source.title())
                        .append(" (").append(hit.locator()).append(")\n")
                        .append(hit.text()).append("\n\n");
            }
        }
        sb.append("[독자 질문]\n").append(question);
        return sb.toString();
    }
}
