# 뉴스툰 공개 피드 API

이슈 #2 (GL-ISSUE-002)에서 다루는 응답 규격이다. [JSON Schema](feed.schema.json)와 [응답 예시](examples/)를 프론트 모의 서버와 백엔드 테스트가 함께 읽는다. 두 GET 요청 모두 로그인 없이 사용할 수 있고 응답은 UTF-8 JSON이다.

## 바로 확인하기

Node.js 24와 pnpm 11로 저장소 루트에서 실행한다.

```shell
cd frontend
pnpm install --frozen-lockfile
pnpm dev:feed
```

기본 주소는 `http://127.0.0.1:3000`이다. 다음 경로를 브라우저에서 열면 JSON을 볼 수 있다.

| 요청 | 상태 | 응답 예시 |
| --- | --- | --- |
| [GET /api/toons](http://127.0.0.1:3000/api/toons) | 200 | [국내외 뉴스툰 목록](examples/feed.json) |
| [GET /api/toons?category=SOCIETY](http://127.0.0.1:3000/api/toons?category=SOCIETY) | 200 | [조건에 맞는 기사가 없는 목록](examples/feed-empty.json) |
| [GET /api/toons/102](http://127.0.0.1:3000/api/toons/102) | 200 | [정책브리핑 · 디지털제품여권](examples/policy-briefing.json) |
| [GET /api/toons/101](http://127.0.0.1:3000/api/toons/101) | 200 | [Global Voices · 나빌 라자브](examples/global-voices.json) |
| [GET /api/toons?size=51](http://127.0.0.1:3000/api/toons?size=51) | 400 | [입력 오류](examples/invalid-parameter.json) |
| [GET /api/toons/999](http://127.0.0.1:3000/api/toons/999) | 404 | [공개 기사 없음](examples/toon-not-found.json) |

`dev:feed`에서만 [모의 라우터](../../frontend/mocks/feed.js)를 켠다. 기존 `pnpm dev`와 Vue 화면은 그대로 유지된다. 이미지 경로는 예시이며 JPEG 파일은 제공하지 않는다. Spring Boot 조회 API는 #10, Vue의 실제 데이터 연동은 #12에서 진행한다.

## 목록 조회

`GET /api/toons?category=GLOBAL&page=0&size=20`

| 쿼리 | 기본값 | 허용값 |
| --- | --- | --- |
| `category` | `ALL` | 전체 `ALL`, 국내 전체 `DOMESTIC`, 정책 `POLICY`, 경제 `ECONOMY`, IT·과학 `IT`, 사회 `SOCIETY`, 해외 `GLOBAL` |
| `page` | `0` | 0부터 시작하는 페이지 번호. 최대 2147483647 |
| `size` | `20` | 한 페이지에 1~50건 |

- 생략한 항목에만 기본값을 적용한다. 세 항목은 각각 하나만 허용한다. 빈 값, 소문자 카테고리, 음수, 소수, 앞에 0을 붙인 숫자는 400이다.
- 공개된 뉴스툰을 먼저 필터링하고 원문 발행일 내림차순, 같은 날에는 뉴스툰 ID의 숫자값 내림차순으로 정렬한다. `DOMESTIC`은 국내 네 분야를 합친 필터다. `ALL`과 `DOMESTIC`은 기사에 저장하지 않는다.
- 응답의 `items`는 카드 배열이다. `page`와 `size`는 적용한 요청값, `totalElements`는 필터링 후 전체 건수다. `hasNext`는 다음 페이지에 기사가 있으면 `true`다.
- 마지막 페이지를 넘어가도 200과 빈 배열을 반환하고 전체 건수는 유지한다. 기사 두 건인 예시에서 `?page=1&size=1`은 해외 한 건, `?page=2&size=1`은 빈 배열과 `totalElements: 2`를 반환한다.

## 상세 조회와 릴스 구성

`GET /api/toons/{toonId}`는 목록 카드 필드에 `cuts`를 추가한다. 목록에는 대표 이미지만 보내고 홈의 네 컷 미리보기와 릴스는 선택한 기사의 상세를 사용한다. 목록·상세 조회나 미리 불러오기는 시청 횟수에 반영하지 않는다.

2차 통계에서 [릴스 시청 흐름](../USE_CASE.md)에 맞춰 `POST /api/toons/{toonId}/view-events`를 연동한다. 첫 컷을 표시하면 본편 시작을, 네 컷을 모두 본 뒤 마무리에 도착하면 마무리 도달을 기록한다. 같은 보기 세션과 기사에서 각 이벤트는 한 번만 집계한다.

| 필드 | 규칙 |
| --- | --- |
| `id` | 뉴스툰의 양의 BIGINT 키를 10진수 문자열로 전달한다. 범위는 1~9223372036854775807이다. 원문 기사 키와 구분하고 Vue에서 숫자로 변환하지 않는다. |
| `title`, `summary` | 한국어 표지 제목과 한 줄 요약. 요약은 목록 소개와 마무리에 사용한다. |
| `category` | 국내 네 분야 또는 `GLOBAL` 중 하나다. |
| `thumbnailUrl` | 첫 컷과 같은 이미지 URL이다. 서버의 파일 경로는 공개하지 않는다. |
| `source` | 원문 한 건의 참고문헌이다. 목록과 상세에 같은 내용을 싣는다. |
| `cuts` | 상세 전용이다. `cutOrder` 1~4, `beat`는 `SETUP → DEVELOPMENT → TURN → RESOLUTION` 순서이며 정확히 네 개다. |

[생성 규격](../comic-generation/README.md)에 맞춰 Vue가 여섯 장을 구성한다. 표지와 마무리의 참고문헌 번호는 같은 원문을 가리키는 `[1]`이다.

1. **표지**에 `title`, `thumbnailUrl`, 출처 번호를 표시한다. 해외는 저자와 원문 링크도 표시한다.
2. **본편**은 `cuts` 순서대로 표시한다. 각 컷에 `imageUrl`과 대체 텍스트 `altText`를 제공한다. `captionText`는 1~48자, `note`는 1~36자 또는 `null`이다. `bubbleType`이 `SPEECH` 또는 `THOUGHT`이면 `speakerName`이 필요하고, `NARRATION`이면 `null`이다.
3. **마무리**에서 자동 전환을 멈추고 `summary`와 아래 참고문헌을 보인다. 네 컷 한눈에 보기는 `cuts`만 사용한다.

대표 이미지와 첫 컷은 `/images/toons/{generationId}/01.jpg`를 사용하고 나머지 컷은 같은 폴더의 `02.jpg`, `03.jpg`, `04.jpg`를 순서대로 연결한다. 생성 버전마다 경로를 바꾸고 네 컷과 출처를 모두 갖춘 공개본만 노출한다. 스키마가 컷별 파일명을 검증하고 모의 서버와 백엔드 계약 테스트가 모든 경로의 생성 폴더까지 대조한다.

## 원문 출처

`source`의 모든 키는 필수다. `title`은 원문 제목, `publisher`는 기관 또는 매체, `publishedDate`는 원문에 표기된 발행일(`YYYY-MM-DD`), `url`은 기사 개별 주소다. `license.url`은 이용 조건으로 연결하고, `adaptation`은 번역 및 재구성 사실을 알린다.

| 공급원 | `sourceProvider` | `language` | `author` | `license.code` |
| --- | --- | --- | --- | --- |
| 정책브리핑 | `POLICY_BRIEFING` | `KO` | 개인 저자가 없으면 `null`로 보내고 기관을 표시 | `KOGL_1` |
| Global Voices | `GLOBAL_VOICES` | `EN` | 원저자 필수 | `CC_BY` |

표시 순서는 `[1] 저자 또는 기관 (발행일). 원문 제목. 매체. 원문 링크. 이용 조건 링크. 재구성 안내.`로 한다. 기관과 저자가 같으면 한 번만 표시한다. 원문은 새 탭으로 열고 기존 컷 위치를 유지한다. 샘플의 이용 조건은 해당 응답의 예시다. 수집한 기사의 이용 조건과 제휴 전재 여부는 #6에서 건별로 확인한다.

## 오류 처리

오류는 공통으로 `code`, `message`, `field`를 보낸다. 프론트는 코드로 분기하고 사용자에게 한국어 메시지를 표시한다. `/api/toons/%`처럼 경로를 디코딩할 수 없거나 ID가 양의 BIGINT 범위를 벗어나면 400 JSON 응답에 `INVALID_PARAMETER`와 `field: "toonId"`를 담는다.

| HTTP | `code` | `field` | 처리 |
| --- | --- | --- | --- |
| 400 | `INVALID_PARAMETER` | `category`, `page`, `size`, `toonId` 중 하나 | 입력값을 수정한다. |
| 404 | `TOON_NOT_FOUND` | `null` | 유효한 ID에 해당하는 공개본이 없을 때 목록으로 돌아간다. |
| 500 | `INTERNAL_ERROR` | `null` | 내부 예외 내용을 숨기고 재시도를 안내한다. |

## 계약 변경과 검증

응답을 변경할 때는 [스키마](feed.schema.json), 예시, 이 문서를 같은 MR에서 수정한다. 테스트는 로컬 샘플을 사용하며 외부 인증키나 DB가 필요 없다.

| 실행 위치 | 명령 | 검증 내용 |
| --- | --- | --- |
| `frontend/` | `pnpm test:feed` | 임시 포트에서 [HTTP 테스트](../../frontend/test/feed.test.js)로 기본값, 필터, 페이지, 상세, 빈 목록, 400과 404를 확인한다. |
| `backend/` | Windows `.\mvnw.cmd verify`, Linux/macOS `./mvnw verify` | [JUnit 테스트](../../backend/src/test/java/io/newstoon/FeedContractTest.java)에서 예시를 JSON Schema 2020-12로 검증하고 목록·상세 일치 여부와 잘못된 컷·출처의 거부를 확인한다. |
