package io.newstoon.rag;

import io.newstoon.rag.PassageIndex.Hit;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** 현재 기사에서 검색한 한국어 근거를 그대로 발췌한다. 질문과 답변 예시 파일은 읽지 않는다. */
@Component
final class LocalAnswer implements ChatService.Answerer {
    private static final double MIN_COVERAGE = 0.30;
    private static final Pattern HEADCOUNT = Pattern.compile("몇\\s*(명|사람)|인원|참여자\\s*수");
    private static final Pattern PEOPLE = Pattern.compile("[0-9]+(?:[,.][0-9]+)*\\s*[천만억]?\\s*(명|사람)");
    private static final Pattern COST = Pattern.compile("금액|가격|요금|비용(?!량)|몇\\s*원");
    private static final Pattern CAPACITY = Pattern.compile("설비\\s*용량");
    private static final Pattern POWER = Pattern.compile("(?i)\\d[\\d,.]*\\s*(?:[kmgt]?w|(?:킬로|메가|기가|테라)?와트)");
    private static final Pattern AGE = Pattern.compile("나이|연령|몇\\s*(살|세)");
    private static final Pattern AGE_VALUE = Pattern.compile("\\d+\\s*(?:살|세(?!금)|대(?![가-힣]))");
    private static final Pattern MONEY = Pattern.compile("\\d[\\d,.]*\\s*[천만억]?\\s*(원|달러|유로)");
    private static final Pattern YEAR = Pattern.compile("\\d{4}년");
    private static final Pattern WHEN = Pattern.compile("언제|몇\\s*년|연도|시기");
    private static final Pattern DATE = Pattern.compile("날짜|며칠|몇\\s*[월일]|시행일");
    private static final Pattern DAY = Pattern.compile("\\d{1,2}월\\s*\\d{1,2}일|\\d{4}[-./]\\s*\\d{1,2}[-./]\\s*\\d{1,2}");
    private static final Pattern TIME = Pattern.compile("\\d{4}년|\\d{1,2}월|내년|올해|지난해");

    @Override
    public Optional<String> answer(String question, List<Hit> evidence) {
        var text = evidence.stream().map(Hit::text).collect(Collectors.joining("\n"));
        var query = LocalEmbedding.encode(question);
        var covered = LocalEmbedding.encode(text);
        long shared = query.stream().filter(covered::contains).count();
        if (query.isEmpty() || shared < query.size() * MIN_COVERAGE) return Optional.empty();

        // 주제나 연도만 일치하는 문단에서 인원수나 시행일을 추측하지 않는다.
        if (HEADCOUNT.matcher(question).find() && !PEOPLE.matcher(text).find()) return Optional.empty();
        boolean capacity = CAPACITY.matcher(question).find();
        if (capacity && !POWER.matcher(text).find()) return Optional.empty();
        if ((COST.matcher(question).find() || !capacity && question.contains("얼마인가"))
                && !MONEY.matcher(text).find()) return Optional.empty();
        if (AGE.matcher(question).find() && !AGE_VALUE.matcher(text).find()) return Optional.empty();
        if (YEAR.matcher(question).results().anyMatch(year -> !text.contains(year.group()))) return Optional.empty();
        boolean hasDate = DAY.matcher(text).find();
        if (DATE.matcher(question).find() && !hasDate) return Optional.empty();
        if (WHEN.matcher(question).find() && !hasDate && !TIME.matcher(text).find()) return Optional.empty();

        return Optional.of(IntStream.range(0, evidence.size())
                .mapToObj(i -> evidence.get(i).text() + " [" + (i + 1) + "]")
                .collect(Collectors.joining("\n\n")));
    }
}
