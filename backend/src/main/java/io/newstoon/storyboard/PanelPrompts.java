package io.newstoon.storyboard;

import io.newstoon.image.PanelException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.newstoon.storyboard.StoryboardDocument.*;

@Component
public final class PanelPrompts {
    private static final Pattern FIELD = Pattern.compile("\\{\\{([a-z_]+)}}");
    private final JsonMapper json = JsonMapper.builder().build();
    private final StoryboardContract contract = new StoryboardContract();
    private final String template;

    public PanelPrompts() {
        String markdown = StoryboardContract.resource("panel-image.prompt.md");
        String fence = "```";
        int start = markdown.indexOf(fence + "text");
        int end = markdown.indexOf(fence, start + 7);
        if (start < 0 || end < 0) {
            throw new IllegalStateException("컷 이미지 프롬프트를 확인하세요.");
        }
        // 두 번째 블록은 Vue용 표지·자막·출처 설명이므로 전송하지 않는다.
        template = markdown.substring(start + 7, end).strip();
    }

    public List<String> build(StoryboardDocument document) {
        contract.validateForImages(document);
        return document.storyboard().cuts().stream().map(cut -> render(document, cut)).toList();
    }

    private String render(StoryboardDocument document, Cut cut) {
        var characters = document.request().characters().stream()
                .filter(c -> cut.castIds().contains(c.characterId()))
                .map(c -> {
                    if (c.referenceImageKey() != null) {
                        // 현재 GMS 생성 경로는 텍스트 입력만 지원한다. 로컬 파일 키를 프롬프트에 넣지 않는다.
                        throw new PanelException(PanelException.Reason.UNSUPPORTED_REFERENCE, cut.cutOrder());
                    }
                    return Map.of("characterId", c.characterId(), "displayName", c.displayName(),
                            "appearance", c.appearance());
                }).toList();
        var fields = Map.of(
                "cut_order", Integer.toString(cut.cutOrder()), "beat", cut.beat(),
                "visual_direction", json.writeValueAsString(document.request().style().visualDirection()),
                "world_json", json.writeValueAsString(document.storyboard().world()),
                "characters_json", json.writeValueAsString(characters),
                "shot", json.writeValueAsString(cut.shot()),
                "action", json.writeValueAsString(cut.action()),
                "key_visual", json.writeValueAsString(cut.keyVisual()));
        return FIELD.matcher(template).replaceAll(match -> Matcher.quoteReplacement(fields.get(match.group(1))));
    }
}
