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

    private record Appearance(String characterId, String displayName, String appearance) { }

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
        return build(document, false);
    }

    public List<String> build(StoryboardDocument document, boolean edit) {
        contract.validateForImages(document);
        if (edit && !ComicDuo.DOOLY_DOUNER.name().equals(document.request().style().styleKey())) {
            throw new PanelException(PanelException.Reason.UNSUPPORTED_REFERENCE, 0);
        }
        return document.storyboard().cuts().stream().map(cut -> render(document, cut, edit)).toList();
    }

    private String render(StoryboardDocument document, Cut cut, boolean edit) {
        var characters = document.request().characters().stream()
                .filter(c -> cut.castIds().contains(c.characterId()))
                .map(c -> {
                    if (c.referenceImageKey() != null) {
                        // 개별 인물의 파일 키는 허용하지 않는다. 서버 원화는 별도 전송한다.
                        throw new PanelException(PanelException.Reason.UNSUPPORTED_REFERENCE, cut.cutOrder());
                    }
                    return new Appearance(c.characterId(), c.displayName(), c.appearance());
                }).toList();
        var fields = Map.of(
                "cut_order", Integer.toString(cut.cutOrder()), "beat", cut.beat(),
                "visual_direction", json.writeValueAsString(document.request().style().visualDirection()),
                "world_json", json.writeValueAsString(document.storyboard().world()),
                "characters_json", json.writeValueAsString(characters),
                "shot", json.writeValueAsString(cut.shot()),
                "action", json.writeValueAsString(cut.action()),
                "key_visual", json.writeValueAsString(cut.keyVisual()));
        String prompt = FIELD.matcher(template).replaceAll(match -> Matcher.quoteReplacement(fields.get(match.group(1))));
        if (!edit) return prompt;
        return """
                [기준 그림 부분 편집]
                입력 그림에서 필요한 부분만 수정한다. 목록에 있는 인물의 얼굴은 원본을 그대로 붙인 듯 보존한다.
                왼쪽 도우너의 앞니와 오른쪽 둘리의 흰 혀, 비대칭 눈매, 검은 동공과 빗금, 입가 주름은 다시 디자인하지 않는다.
                표정 변화보다 원래 눈과 입의 형태를 우선한다. 위쪽 얼굴을 가리지 말고 아래쪽 손동작과 소품 위주로 바꾼다.
                장면에 없는 인물과 소품은 지운다. 라디오가 기사와 관계없으면 해당 장면의 물건으로 교체한다.
                새 부분도 원화와 같은 가느다란 픽셀 선과 페인트통 단색으로 그린다. 흰 배경을 유지한다.

                """ + prompt;
    }
}
