package io.newstoon.feed;

import io.newstoon.storyboard.ComicDuo;
import io.newstoon.storyboard.StoryboardContract;
import io.newstoon.storyboard.StoryboardDocument.CharacterPreset;
import io.newstoon.storyboard.StoryboardDocument.Style;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static io.newstoon.feed.VariantException.invalid;

@Component
final class VariantStyles {
    static final int MAX_LENGTH = 60;
    static final int DAILY_LIMIT = 3;
    private static final Pattern KEYWORDS = Pattern.compile("[\\p{L}\\p{N} ,·-]+");
    private static final List<String> PEOPLE = List.of("MINJI", "MARKET_GUIDE");
    private static final List<String> ANIMALS = List.of("BAMI", "YEONDU");
    private static final Map<String, List<String>> DEFAULTS = defaultCasts();

    private static Map<String, List<String>> defaultCasts() {
        var casts = new HashMap<>(Map.of("EDITORIAL", PEOPLE, "PASTEL_CUTE", ANIMALS,
                "SITCOM_2D", PEOPLE, "RETRO_COMIC", PEOPLE, "CUSTOM", ANIMALS));
        for (var duo : ComicDuo.values()) casts.put(duo.name(), duo.characterIds());
        return Map.copyOf(casts);
    }

    private final StoryboardContract contract;
    final String version;

    VariantStyles(StoryboardContract contract, @Value("${NEWSTOON_VARIANT_PROMPT_VERSION:v2}") String version) {
        if (!version.matches("[A-Za-z0-9._-]{1,64}")) throw new IllegalArgumentException("잘못된 변형 프롬프트 버전");
        this.contract = contract;
        this.version = version;
    }

    record Catalog(List<Style> styles, List<CharacterPreset> characters, Map<String, List<String>> defaultCharacterIds,
                   String promptVersion, int customMaxLength, int dailyCustomLimit, boolean localConfigured) { }

    Catalog catalog(boolean local) {
        return new Catalog(contract.styles(), contract.characters(), DEFAULTS, version, MAX_LENGTH, DAILY_LIMIT, local);
    }

    record Choice(Style style, List<CharacterPreset> characters) {
        boolean custom() { return "CUSTOM".equals(style.styleKey()); }
    }

    Choice select(String key, List<String> ids, String customPrompt) {
        if (key == null || !DEFAULTS.containsKey(key)) throw invalid("styleKey");
        if (ids == null) ids = DEFAULTS.get(key);
        if (ids.isEmpty() || ids.size() > contract.characters().size() || new HashSet<>(ids).size() != ids.size()) {
            throw invalid("characterIds");
        }
        var cast = ids.stream().map(id -> contract.characters().stream()
                .filter(c -> c.characterId().equals(id)).findFirst().orElseThrow(() -> invalid("characterIds"))).toList();
        if ("CUSTOM".equals(key)) return new Choice(customStyle(customPrompt), cast);
        if (customPrompt != null) throw invalid("customPrompt");
        var style = contract.styles().stream().filter(s -> s.styleKey().equals(key)).findFirst()
                .orElseThrow(() -> invalid("styleKey"));
        return new Choice(style, cast);
    }

    private Style customStyle(String raw) {
        if (raw == null || raw.length() > 512) throw invalid("customPrompt");
        String text = Normalizer.normalize(raw, Normalizer.Form.NFC);
        if (!KEYWORDS.matcher(text).matches() || text.codePoints().noneMatch(Character::isLetterOrDigit)) {
            throw invalid("customPrompt");
        }
        text = text.strip().replaceAll(" +", " ");
        if (text.codePointCount(0, text.length()) > MAX_LENGTH) throw invalid("customPrompt");
        return new Style("CUSTOM", "오리지널 캐릭터의 외형과 화풍을 묘사하는 키워드: " + text,
                "선택한 인물의 말투를 유지하고 기사에 없는 사실을 추가하지 않는다.");
    }
}
