package io.newstoon.storyboard;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static io.newstoon.storyboard.StoryboardDocument.*;
import static io.newstoon.storyboard.StoryboardException.Reason.*;

final class StoryboardRules {
    private static final Pattern KOREAN = Pattern.compile("[가-힣]");
    private static final String VALUE = "([0-9]+(?:\\.[0-9]+)?)";
    private static final Pattern NUMBER = Pattern.compile(VALUE + "\\s*(%p?)?");
    private static final Pattern KOREAN_NUMBER = Pattern.compile(
            VALUE + "\\s*(%p?|[년월일]|(?:[천만억조]\\s*)?(?:원|달러))?");

    private StoryboardRules() { }

    static void validate(StoryboardDocument document) {
        var board = document.storyboard();
        var source = document.request().article();
        Set<String> characters = document.request().characters().stream()
                .map(CharacterPreset::characterId).collect(Collectors.toSet());
        Pattern numbers = "KO".equals(source.language()) ? KOREAN_NUMBER : NUMBER;
        requireKorean(board.headline());
        checkNumbers(numbers, board.headline(), source.evidence());
        for (Cut cut : board.cuts()) {
            if (!characters.containsAll(cut.castIds())) {
                throw new StoryboardException(INVALID_CAST, "입력에 없는 등장인물입니다.");
            }
            Overlay overlay = cut.overlay();
            if (overlay.speakerId() != null && !cut.castIds().contains(overlay.speakerId())) {
                throw new StoryboardException(INVALID_SPEAKER, "화자가 해당 컷에 등장하지 않습니다.");
            }
            List<Evidence> cited = document.evidenceFor(cut);
            if (cited.size() != cut.evidenceIds().size()) {
                throw new StoryboardException(UNKNOWN_EVIDENCE, "원문에 없는 근거 ID입니다.");
            }
            requireKorean(overlay.captionText());
            if (cut.action().isBlank() || cut.keyVisual().isBlank()
                    || (overlay.note() != null && overlay.note().isBlank())) {
                throw new StoryboardException(INVALID_RESPONSE, "장면이나 보조 자막이 공백입니다.");
            }
            checkNumbers(numbers, overlay.captionText(), cited);
            if (overlay.note() != null) {
                checkNumbers(numbers, overlay.note(), cited);
            }
        }
    }

    private static void requireKorean(String text) {
        if (!KOREAN.matcher(text).find()) {
            throw new StoryboardException(INVALID_RESPONSE, "제목과 각 컷의 자막은 한국어로 작성해야 합니다.");
        }
    }

    // 날짜 범위의 생략된 단위(10~31일)는 허용한다. 기간과 조건의 의미는 원문 대조가 필요하다.
    private static void checkNumbers(Pattern pattern, String text, List<Evidence> evidence) {
        Set<String> facts = new HashSet<>();
        for (Evidence item : evidence) {
            facts.addAll(numbers(pattern, item.text(), true));
        }
        if (!facts.containsAll(numbers(pattern, text, false))) {
            throw new StoryboardException(UNSUPPORTED_NUMBER, "연결한 근거에 없는 숫자나 단위입니다.");
        }
    }

    private static Set<String> numbers(Pattern pattern, String text, boolean source) {
        String normalized = text.replaceAll("(?<=\\d),(?=\\d{3}(?!\\d))", "")
                .replaceAll("(?i)(?<=\\d)\\s*(?:percent\\b|퍼센트)", "%");
        var matches = pattern.matcher(normalized);
        Set<String> values = new HashSet<>();
        while (matches.find()) {
            String value = matches.group(1);
            String unit = matches.group(2) == null ? "" : matches.group(2).replaceAll("\\s+", "");
            values.add(value + unit);
            if (source && unit.matches("[년월일]")) {
                values.add(value);
            }
        }
        return values;
    }
}
