package io.newstoon.storyboard;

import java.util.List;

/** 두 인물의 화면 배치 순서. 대화 역할은 각 프리셋의 role을 따른다. */
public enum ComicDuo {
    TORI_CLAY("TORI", "GOMI"),
    DOOLY_DOUNER("DOUNER", "DOOLY"),
    HAND_DRAWN("DOYUN", "SEOYUN"),
    YELLOW_SITCOM("JUN", "RUBY");

    private final List<String> characterIds;

    ComicDuo(String left, String right) {
        characterIds = List.of(left, right);
    }

    public List<String> characterIds() {
        return characterIds;
    }
}
