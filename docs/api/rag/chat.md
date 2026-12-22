# 기사별 질문 API

`POST /api/toons/{toonId}/chat`은 현재 공개된 뉴스툰에 연결된 근거에서 답을 제공한다. 회원과 비회원 모두 사용할 수 있다. 질문은 저장하지 않고 조회수도 올리지 않는다. 기본값(`NEWSTOON_CHAT_ENABLED=false`)은 외부 모델 호출 없이 로컬 발췌(`answerType: "LOCAL"`)로 동작하며, `NEWSTOON_CHAT_ENABLED=true`와 `NEWSTOON_CHAT_*` 설정이 있을 때만 GMS LLM 답변(`answerType: "GMS"`)을 사용한다.

## 추천 질문 조회

`GET /api/toons/{toonId}/chat/suggestions`는 회원과 비회원 모두 사용할 수 있다. 피드에서 받은 문자열 ID로 조회한다. 백엔드는 성공 응답의 `X-NewsToon-Chat-Mode` 헤더에 현재 답변 방식(`LOCAL` 또는 `GMS`)을 표시한다. 팀 데이터 검증 도구는 `LOCAL`을 확인한 경우에만 질문을 전송한다. 아래는 국내 기사 응답 예시다.

```json
{
  "toonId": "13",
  "questions": [
    "수리·재활용 업체에 어떤 정보를 제공할 계획인가요?",
    "소비자는 어디에 표시된 코드를 스캔하면 되나요?",
    "스마트폰이 없어도 디지털제품여권을 열 수 있나요?"
  ]
}
```

- [검수한 질문 목록](../../../backend/src/main/resources/chat-suggestions.json)은 공급자, 기사 키와 수정 차수로 구분한다. 각 질문의 `passageId`와 핵심 구절 `anchor`가 현재 검색 색인의 같은 문단에 있어야 노출한다. 시연용 20편은 각 3개다. #63의 근거를 복원했다면 DB를 바꾸거나 다시 등록할 필요가 없다.
- 추천을 조회할 때는 답변을 생성하지 않는다. 버튼을 누르면 해당 문장만 아래 질문 API로 보낸다. 답변 아래에 인용 번호, 출처 링크와 문단 위치가 표시된다.
- 근거가 없거나 검수한 질문이 없으면 200과 빈 `questions` 배열을 반환한다. 잘못된 ID는 400, 미등록·비공개 뉴스툰은 404다. 화면에서는 빈 목록과 요청 오류를 구별하고 오류 시 다시 시도할 수 있다. 어느 경우에도 직접 입력할 수 있다.
- 새 기사를 추가할 때는 질문과 핵심 구절을 함께 검수한다. 시연 전용 DB로 서버를 켠 뒤 저장소 루트에서 `node docs/api/rag/verify-demo.mjs`를 실행해 모든 질문의 답변과 인용 위치를 확인한다.

## 질문 전송

`Content-Type: application/json`으로 문자열 필드 `question` 하나만 보낸다. 입력 길이는 앞뒤 공백을 포함해 유니코드 코드 포인트 기준 1~300자다. 공백뿐인 입력, 중복 필드, 추가 필드, 숫자와 배열은 거절한다. 경로에는 [피드](../README.md)에서 받은 문자열 ID를 쓴다. 예시 번호를 고정하거나 숫자로 변환하지 않는다.

```json
{"question":"키오스크"}
```

## 성공 응답

아래 예시는 정책브리핑 디지털제품여권 뉴스툰이 `1`로 등록된 경우다. 인용은 `[1]`부터 시작하며 각 번호가 `citations[].number`에 대응한다. 원문은 `ARTICLE`, 추가 자료는 `SUPPLEMENT`다. 링크는 해당 문서의 원문 주소이고 `updatedOn`은 근거 갱신일이다.

```json
{
  "toonId": "1",
  "status": "ANSWERED",
  "answerType": "LOCAL",
  "answer": "EU의 디지털제품여권 안내에 따르면 스마트폰이 없어도 온라인 쇼핑 중 노트북으로 여권을 열 수 있다. 일부 매장에서는 전용 기기나 키오스크로 확인할 수도 있다. [1]",
  "citations": [
    {
      "number": 1,
      "passageId": "eu-dpp-devices",
      "partNo": 1,
      "locator": "Consumers · 15. What if a consumer does not own a smartphone?",
      "kind": "SUPPLEMENT",
      "title": "Frequently Asked Questions on the Digital Product Passport (DPP)",
      "publisher": "European Commission",
      "url": "https://single-market-economy.ec.europa.eu/single-market/digital-product-passport/explore-our-faqs_en",
      "updatedOn": "2026-12-18"
    }
  ]
}
```

같은 질문을 근거가 없는 다른 기사에서 하면 HTTP 200과 함께 다음과 같이 응답한다.

```json
{
  "toonId": "2",
  "status": "INSUFFICIENT_EVIDENCE",
  "answerType": "LOCAL",
  "answer": "현재 기사와 연결된 자료만으로는 질문에 답하기 어렵습니다.",
  "citations": []
}
```

[검색](README.md#기사별-근거-검색) 결과가 비거나 [로컬 답변기](../../../backend/src/main/java/io/newstoon/rag/LocalAnswer.java)가 근거 부족으로 판단하면 출처를 표시하지 않는다. 질문의 글자 조합 중 30% 이상이 근거에 있어야 한다. 인원, 비용, 날짜, 시기나 특정 연도를 물으면 관련 수치와 표현이 있는지도 확인한다. 이 규칙은 질문의 의미를 완전히 판별할 수 없다. 동의어를 놓치거나 질문과 무관한 수치를 구별하지 못할 수 있다.

### GMS LLM 답변 활성화 (선택)

자연어 질문 의도 파악이나 기사에 직접 없는 배경 개념 설명이 필요할 때는 개인용 `backend/config/application-secrets.yml`에 공통 키를 채우고 `NEWSTOON_CHAT_ENABLED`를 켠 뒤 서버를 재시작한다. [설정 양식](../../../backend/config/application-secrets.example.yml)을 사용하거나 아래 설정을 환경변수로 주입할 수 있다.

```yaml
NEWSTOON_CHAT_ENABLED: true
NEWSTOON_CHAT_PROVIDER: OPENAI_COMPATIBLE
NEWSTOON_CHAT_BASE_URL: https://gms.ssafy.io/gmsapi/api.openai.com/v1
NEWSTOON_CHAT_MODEL: gpt-4o-mini
NEWSTOON_CHAT_OUTPUT_PARAMETER: MAX_TOKENS
NEWSTOON_CHAT_API_KEY: "${NEWSTOON_GMS_API_KEY:}"
```

- 서버는 현재 공개 기사의 본문·요약과 연결된 근거 문단(유사도 높은 문단 우선, 최대 6개)을 질문과 함께 GMS `/chat/completions`에 전달한다.
- 응답의 `answerType`은 `"GMS"`다. 답변에서 실제 인용한 `[번호]`만 `1`부터 순차 재부여해 `citations`와 일치시킨다.
- 기사 근거 밖의 일반 배경 개념을 설명한 경우에는 `status: "ANSWERED"`, `citations: []`로 반환하며 화면에 **AI 배경 설명**으로 표시한다.
- 공급자 오류나 빈 응답은 내부 정보를 숨기고 `502 AI_UNAVAILABLE`로 반환한다.

## 오류 응답

오류 본문은 `{"code":"INVALID_PARAMETER","message":"question에 공백이 아닌 1~300자의 질문을 입력하세요.","field":"question"}` 형식이다. 필드와 무관한 오류에는 `field`가 `null`이다.

| HTTP | code | 처리 |
| --- | --- | --- |
| 400 | `INVALID_PARAMETER` | `toonId` 또는 `question`을 수정한다. |
| 401 | `INVALID_TOKEN` 등 | 선택적으로 보낸 인증 토큰이 유효한지 확인한다. |
| 404 | `TOON_NOT_FOUND` | 비공개 또는 미등록 작품이다. 피드를 갱신한다. |
| 502 | `AI_UNAVAILABLE` | AI 응답기 실패를 표시한다. 현재 로컬 구성에서는 테스트 대역으로만 재현한다. |
| 500 | `INTERNAL_ERROR` | 조회 등 서버 처리에 실패했다. 잠시 후 다시 시도한다. |

## 화면 연동

- [질문 패널](../../../frontend/src/components/ArticleChat.vue)은 릴스와 공개본 상세에서 같은 [질문 처리 코드](../../../frontend/src/readerChat.js)를 사용한다. Express가 질문 하나만 Spring Boot에 전달한다. 기사 본문, 이전 대화, 인증 정보, 스타일이나 모델 설정은 보내지 않는다.
- `answerType: LOCAL`은 화면에서 ‘로컬 발췌’, `answerType: GMS`는 출처가 있으면 ‘AI 답변’, 배경 설명으로 출처가 없으면 ‘AI 배경 설명’으로 표시한다. 미리 저장한 예시 답변은 사용하지 않는다. `answer`를 일반 텍스트로 렌더링하고 출처 링크는 `citations`에서만 만든다.
- 요청을 시작할 때의 ID와 현재 뉴스툰 ID를 대조하고, 작품이 바뀌면 이전 요청의 성공·오류를 현재 대화에 추가하지 않는다. `INSUFFICIENT_EVIDENCE`는 정상 결과로 처리한다.

- 완료한 문답은 현재 페이지 메모리에서 기사별로 보관한다. 기사를 바꾸면 입력 중인 문장과 실패 상태를 지우고 진행 중인 요청을 취소한다. 초기화는 해당 기사의 대화만 지운다. 새로고침하면 모든 대화가 사라진다.

## 화면 확인

1. 아래 절차로 서버를 켠 뒤 `frontend/`에서 `pnpm dev`를 실행하고 [릴스](http://127.0.0.1:3000/reels)의 **AI에게 질문하기**을 연다. `/toons/{toonId}`에서도 같은 질문을 확인할 수 있다. `pnpm dev:feed`는 모의 피드 전용이라 질문을 사용할 수 없다.
2. 디지털제품여권 기사에 “한국의 소비자용 정보와 EU에서 스마트폰 없이 확인하는 방법은?”을 보낸다. 인용 번호와 정책브리핑 원문, EU 추가 자료의 링크를 각각 대조한다.
3. 해외 기사로 전환한 뒤 “키오스크”를 묻는다. 이전 답변과 링크가 사라지고 근거 부족 안내가 나와야 한다. “센터가 보고서와 호소문을 내는 두 언어는?”을 보내 걸프 인권센터의 추가 자료를 확인한다.
4. 로컬 Spring 서버를 멈춘 채 질문을 보내고 서버를 다시 실행한다. **같은 질문 다시 시도**를 눌러 질문이 중복되지 않는지 확인한다. `pnpm test:chat`은 요청 대기, 전환 직후 돌아온 응답, 초기화와 재시도를 서버 없이 검증한다.

## 로컬 검증

`backend/`에서 [자료 등록 안내](storage.md)의 임시 DB에 예시 기사와 근거를 등록한 뒤 같은 PowerShell 창에서 서버를 실행한다.

```powershell
java -jar $jar @paths
```

다른 PowerShell 창에서 다음 명령으로 기사별 답변을 비교한다.

```powershell
$api = 'http://127.0.0.1:8080/api/toons'
$body = [Text.Encoding]::UTF8.GetBytes('{"question":"키오스크"}')
foreach ($toon in (Invoke-RestMethod -Uri $api).items) {
    Invoke-RestMethod -Method Post -Uri "$api/$($toon.id)/chat" -ContentType 'application/json' -Body $body |
        ConvertTo-Json -Depth 5
}
```

[통합 테스트](../../../backend/src/test/java/io/newstoon/seed/ChatApiTest.java)는 합성 이미지와 대본으로 GMS 게시 경로와 사전 제작본 등록 경로를 검증한다. 별도의 임시 H2와 로컬 HTTP 서버로 실행하므로 실제 키가 필요 없다. 외부 오류는 [테스트 응답기](../../../backend/src/test/java/io/newstoon/ai/UnavailableChat.java)를 주입해 재현한다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=ChatApiTest" test
```
