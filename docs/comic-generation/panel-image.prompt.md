# 컷 이미지 프롬프트 v2

컷 하나마다 아래 템플릿을 채워 한 장을 요청한다. `characters_json`에는 해당 컷에 등장하는 인물의 전체 외형 설명을 담는다. 참조 이미지는 파일 키를 실제 입력 이미지로 변환해 첨부한다.

```text
용도: 뉴스툰 슬라이드 만화의 한 컷. 출력은 세로 9:16 장면 한 장.
컷 번호와 역할: {{cut_order}} / {{beat}}
화풍: {{visual_direction}}
공통 배경: {{world_json}}
등장인물: {{characters_json}}
구도: {{shot}}
행동: {{action}}
핵심 시각 요소: {{key_visual}}

등장인물 설명의 실루엣, 얼굴, 색상, 의상과 소품을 유지한다.
참조 이미지가 있으면 외형과 채색 기준으로 사용하고 이 컷의 구도와 행동을 따른다.
주요 인물·행동·소품은 가운데에 모아 세로 화면을 채운다.
상단 25%는 말풍선, 하단 15%는 보조 자막이 들어갈 여백으로 남긴다.
간판과 화면은 글자 없는 색면과 기호를 사용한다.
말풍선과 출처 표기는 후편집 영역에 넣는다. 여기서는 장면만 그린다.
```

## 완성본 합성 프롬프트

아래 문구는 슬라이드 완성본을 합성할 때 사용한다. Vue에서 생성한 본편 이미지 4장으로 본편을 구성하고, 표지와 마무리는 제목·대본·출처 데이터로 렌더링한다.

```text
세로형 슬라이드 6장을 순서대로 구성한다.

1장 표지 — {{headline}}을 크게 표시한다. 배경에는 첫 컷의 소품이나 이미지를 사용한다.
           제목 옆 [1]을 마무리 장의 참고문헌 번호와 맞춘다.
2~5장 본편 — 기, 승, 전, 결 순서대로 한 화면에 만화 한 컷을 보여 준다.
              각 컷에 연결된 말풍선과 보조 자막을 얹는다.
6장 마무리 — 위에 {{closing_text}}를 한 줄 정리로 배치한다.
              아래에 밝은 단색 바탕으로 참고문헌 영역을 만들고 다음 항목을 넣는다.

참고문헌
[1] {{author_or_publisher}} ({{published_date}}). {{original_article_title}}. {{publication}}.
{{original_url}}
{{license_label}} · 기사 내용을 한국어 4컷으로 재구성

참고문헌 값은 수집한 기사 메타데이터를 그대로 사용한다.
원문 제목과 URL은 줄을 바꿔 전부 표시한다. 웹 화면에서는 원문 URL과 라이선스를
각각 클릭할 수 있게 하고, 마무리 장에서 자동 전환을 멈춰 읽을 시간을 준다.
```

- `headline`은 `storyboard.headline`을, `closing_text`는 4컷의 요지를 담은 `overlay.captionText`를 사용한다.
- `author_or_publisher`는 `article.author`를 사용하고, 저자명이 비어 있으면 `article.publisher`를 사용한다. `publication`에는 원문 매체명을 적는다. 발행기관이 저자 역할도 맡는 경우 같은 이름은 한 번만 표기한다.
- `published_date`는 `article.publishedDate`를 `YYYY.MM.DD`로 표시한다. `original_article_title`과 `original_url`은 각각 `article.title`과 `article.url`에서 가져온다. 기사 날짜와 작품 생성 날짜를 구별한다.
- `license_label`은 확인된 이용 조건을 이름으로 표시하고 `article.license.url`에 연결한다. Global Voices 작품의 게시물 상단에는 저자명과 클릭할 수 있는 원문 링크도 둔다. [Global Voices 재게시 지침](https://globalvoices.org/about/global-voices-attribution-policy/)

### 해외 정치뉴스 마무리 예시

**한 줄 정리** — 일반 여권 여행자의 이동은 여전히 과제로 남았다.

**참고문헌**

[1] Jean Sovon (2026.12.07). *Capital flows while people are sidelined in China–Africa cooperation*. Global Voices.

[https://globalvoices.org/2026/12/07/capital-flows-while-people-are-sidelined-in-china-africa-cooperation/](https://globalvoices.org/2026/12/07/capital-flows-while-people-are-sidelined-in-china-africa-cooperation/)

[CC BY 3.0](https://creativecommons.org/licenses/by/3.0/) · 기사 내용을 한국어 4컷으로 재구성
