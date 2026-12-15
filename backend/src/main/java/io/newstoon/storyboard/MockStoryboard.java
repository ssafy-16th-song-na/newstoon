package io.newstoon.storyboard;

import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static io.newstoon.storyboard.StoryboardDocument.*;

/** 모의 응답은 기사 내용을 추론하지 않고, 선택된 캐릭터와 로컬 입력의 근거만 연결한다. */
final class MockStoryboard {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private MockStoryboard() { }

    static String response(Request request) {
        var cast = request.characters().stream().map(CharacterPreset::characterId).toList();
        var world = new World("자료실", "오후", "연한 남색", List.of("기사 카드"));
        var cuts = List.of(
                cut(request, cast, 1, "SETUP", "기사 카드를 꺼낸다.", "어떤 소식인지 읽어 볼까요?"),
                cut(request, cast, 2, "DEVELOPMENT", "중요한 문장에 밑줄을 긋는다.", "근거가 되는 문장을 찾았어요."),
                cut(request, cast, 3, "TURN", "메모와 기사를 나란히 놓는다.", "빠뜨린 조건은 없을까요?"),
                cut(request, cast, 4, "RESOLUTION", "출처를 가리킨다.", "원문에서 다시 확인해요."));
        return JSON.writeValueAsString(new Storyboard("모의 실행용 뉴스툰", world, cuts));
    }

    private static Cut cut(Request request, List<String> cast, int order, String beat, String action, String text) {
        var evidence = request.article().evidence();
        String id = evidence.get(Math.min(order, evidence.size()) - 1).evidenceId();
        return new Cut(order, beat, "MEDIUM", cast, action, "기사 카드",
                new Overlay(null, "NARRATION", text, null), List.of(id));
    }
}
