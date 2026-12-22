# GMS 호출 기록과 기사별 예상 비용

관리자가 승인된 시연을 실행하면 대본 요청 한 번으로 본문과 사용량을 읽는다. [실행 정책](../backend/src/main/java/io/newstoon/ai/GenerationPolicy.java)은 외부 전송을 결정하고 [기록 서비스](../backend/src/main/java/io/newstoon/ai/AiUsageRecorder.java)는 전송 시도와 결과를 저장한다. 기본 개발 모드에서는 키와 외부 요청이 필요 없다.

## 기록 시점

1. 기사·프리셋·인증·설정·입력 한도를 검증한다. 제외된 기사, 입력 초과, 모의 실행, 로컬 처리, 사전 제작물과 캐시 적중은 GMS 사용량에 넣지 않는다.
2. 전송 직전 `AiUsage.begin`이 [ai_usage](../backend/src/main/resources/db/schema-h2.sql)에 `PENDING` 한 행과 해당 시점의 단가를 남긴다. 이전 단계가 성공해야 다음 단계를 허용한다. 기록을 시작할 수 없으면 전송을 중단한다.
3. Spring AI의 `chatResponse()`에서 응답 모델, 입력·출력·합계 토큰 수와 대본을 읽는다. 대본 검증을 통과하면 `SUCCESS`, JSON·규격 검증 실패는 `INVALID_RESPONSE`로 확정한다. 두 경우 모두 응답에서 얻은 사용량을 유지한다.
4. 통신 실패와 타임아웃은 `REQUEST_FAILED`로 남긴다. 공급자 수신 여부가 불명확할 수 있다. 중단으로 결과가 없는 `PENDING`도 마찬가지다. 두 상태 모두 자동 재전송하지 않는다.

시작과 결과 확정은 각각 `REQUIRES_NEW`로 커밋한다. 기사 저장이 취소돼도 사용량은 남는다. 자격 증명, 프롬프트, 기사 본문, 질의, 응답 원문과 예외 메시지는 테이블에 저장하지 않는다.

## 실행별 한도와 차단 사유

서버가 허용한 관리자 시연에서 적격 기사 한 건의 대본을 한 번, 본편 1~4번을 각각 한 장씩 순서대로 전송한다. 표지와 마무리는 생성하지 않는다. 호출 직전에 서버 허용과 한도를 다시 확인하고, 모의 실행과 사전 등록에서는 이 경로를 사용하지 않는다.

- [실행 한도 검사](../backend/src/main/java/io/newstoon/ai/GmsRunGuard.java)는 생성 요청 UUID 또는 배치 실행 ID가 같은 대본·본편 기록을 조회한다. 공급원, 기사 키, 정정 차수가 모두 일치해야 한다. 기존 DB의 전송 기록도 포함한다.
- 첫 전송은 잠글 사용량 행이 없어 H2의 `gms_dispatch_lock` 한 행을 사용한다. 로컬 시연에서 한도 검사와 `PENDING` 삽입만 직렬화한다. 커밋 후 잠금을 해제하고 HTTP 요청을 보낸다. [로컬 파일 DB](../backend/src/main/resources/application.yml)는 `WRITE_DELAY=0`으로 커밋 시점에 기록한다.
- `guard.steps(generation)`에서 단계별 결과를, `guard.check(generation, article, call)`에서 해당 요청의 차단 사유를 읽는다. 조회는 전송권을 부여하지 않는다. 실제 전송은 `AiUsage.begin`의 커밋이 성공한 경우에만 가능하다.

| 판정 | 처리 |
| --- | --- |
| `ALLOWED` | 현재 기록상 다음 순서다. 전송 직전에 다시 검사한다. |
| `EXECUTION_CONFLICT` | 같은 배치에 다른 생성 요청이 있다. 원래 요청 ID를 확인한다. |
| `ARTICLE_MISMATCH` | 다른 기사 또는 정정 차수다. 같은 실행에서 변경할 수 없다. |
| `ALREADY_SENT` · `OUT_OF_ORDER` | 이미 전송했거나 순서가 맞지 않는다. |
| `REVIEW_REQUIRED` | 전송 중이거나 중단된 `PENDING`, 통신 실패인 `REQUEST_FAILED`가 있다. 공급자 수신 여부를 확인할 때까지 자동 전송을 중지한다. |
| `INVALID_RESPONSE` | 응답 검증이 실패했다. 유료 재시도 없이 중단하고 기존 공개본을 유지한다. |

`NEWSTOON_GMS_CREDIT_CAP`이 비어 있으면 호출 수만 제한한다. 금액 상한에 값이 있으면 단가 누락은 물론 토큰 단가가 있어도 팀 잔액과 최대 차감액을 확인할 수 없어 `CREDIT_UNVERIFIED`로 중단한다. 장수로 비용을 추산하지 않는다.

## 배치 및 이미지 연동

| 값 | 사용 방법 |
| --- | --- |
| `generation_request_id` | 기사 한 건의 생성 요청 UUID. 기본값은 새 UUID이며 재실행 시 원 요청 ID를 넘긴다. |
| `batch_execution_id` | 실제 배치 실행 ID. 새 실행은 새 ID를 사용한다. 배치 밖에서는 비울 수 있다. |
| `operation_id` | 생성 요청 ID, 용도와 이미지 컷 번호로 만든다. 같은 작업의 재시도는 이 값이 같다. |
| `attempt_id` | 각 전송 시도 UUID. 같은 이벤트를 다시 처리할 때 그대로 사용한다. 실제 재시도에만 새 값을 발급한다. |
| `source_provider`, `source_article_key`, `source_revision` | 기사 저장 전에도 원문과 정정 차수를 구분한다. Global Voices는 차수가 없을 수 있다. |

- #9·#17에서 `policy.start(mode, new AiUsage.Generation(requestId, executionId))`로 연다. 정정은 대본 요청 시 기존 기사 ID를 연결한다. 신규 기사는 게시 트랜잭션에서 `mapper.linkArticle(requestId, articleId)`를 호출한다. 공급원·키·차수가 일치할 때만 연결하며, 게시에 실패하면 연결도 취소된다.
- #8에서는 [공통 규격](../backend/src/main/java/io/newstoon/ai/AiUsage.java)의 `Call(IMAGE, model, cutNo, size, quality)`와 `Attempt.create(run.generation(), article, call)`을 쓴다. 전송 시점에 `begin`이 참일 때만 한 번 호출한다. `finish`에는 같은 시도와 응답 사용량, 확인된 이미지 장수를 전달한다. [관리자 재실행](api/admin-console.md#배치-실행-요청)에서 미수신을 확인하면 `not_sent_confirmed_at`과 `not_sent_confirmed_by`를 기록한다. 이전 시도는 집계에 남기고, 성공한 컷은 재사용한다.
- 문답·임베딩은 기록 형식과 단가 계산만 공유한다. 일반 사용자 요청에 GMS 호출을 연결하지 않는다.

## 금액을 읽는 방법

[호환표](gms-compatibility.md)에서 확인한 요청 모델별 단가를 [AiPricing](../backend/src/main/java/io/newstoon/ai/AiPricing.java)에서 관리한다. 가격이 바뀌면 버전도 바꾼다. 각 전송이 시작될 때 단가·버전·단위·통화를 저장하므로 뒤에 받은 결과와 과거 합계에 새 가격을 적용하지 않는다.

- `TOKEN`은 입력과 출력 단가를 따로 곱한다. 합계 토큰은 대조에만 쓰며 임베딩은 입력만 계산한다. `IMAGE`는 장당 단가가 확인된 경우만 사용한다. 현재 GMS 이미지 단가는 토큰 기준이다.
- 단가나 필요한 사용량을 모르거나 응답 모델명이 요청 모델명과 다르면 `UNKNOWN`과 `NULL`을 저장한다. 명시된 0토큰은 단가가 있을 때 `ESTIMATED`와 0으로 기록한다. 예상액과 실제 차감액은 다를 수 있다.
- [조회 매퍼](../backend/src/main/java/io/newstoon/ai/AiUsageMapper.java)는 기사별로 차수·용도·통화를, 생성 요청별로 배치 실행·통화를 나눠 집계한다. `attempts`는 실패와 미확정 시도를 포함한다. `knownCost`는 산정 가능한 소계다. `unknownCount`가 0인지 함께 확인한다.

## 로컬 검증

`backend/`에서 실행한다. H2와 루프백 서버만 사용한다. 동시 요청과 타임아웃은 모의 서버에서, 중단 복구는 임시 H2 파일에서 검사한다. 과거 재시도 집계는 합성 기록을 사용한다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=GmsRun*Test,AiUsage*Test,AiPricingTest,AiTextClientTest,PanelGenerationTest,GenerationPolicyTest" test
```

예시 단가에서 대본 입력 17토큰과 출력 9토큰은 0.212 Credit이다. 이미지 한 장당 입력 3토큰과 출력 5토큰을 가정하면 네 장과 대본 한 건의 소계는 7.172 Credit이다. 과거 기록에 네 번째 컷의 추가 시도가 있으면 해당 재실행에 1.74 Credit이 별도로 집계된다. 이 수치는 합성 입력으로 계산한 검증용 예시다.

## 관리자 사용량 API

`GET /api/admin/ai/usage?from=2026-12-09&to=2026-12-10&groupBy=EXECUTION`

관리자 인증이 필요하다. 미인증은 401, 일반 회원은 403, 잘못된 값·중복·미지원 파라미터는 400이다. 조회는 외부 모델을 호출하지 않는다. [사용량 기록과 재개 정책](#실행별-한도와-차단-사유)을 따른다.

| 파라미터 | 형식 |
| --- | --- |
| from, to | 필수, 한국시간 YYYY-MM-DD 양끝 포함 1~31일 |
| executionId, articleId | 양의 64비트 정수. 화면과 응답은 문자열 ID를 사용한다. |
| provider | GMS 전체 또는 원문 출처 POLICY_BRIEFING, GLOBAL_VOICES |
| purpose | STORYBOARD, IMAGE, CHAT, EMBEDDING |
| model | 요청 모델명 정확히 일치. 영문, 숫자, 점, 밑줄, 콜론, 슬래시, 하이픈 1~128자 |
| groupBy | DAY(기본)·ARTICLE·EXECUTION 내림차순, MODEL·PURPOSE 사전순 |
| page, size | 0부터, 기본 20개, 최대 50개 |

- 기간 내 전송 시도를 먼저 읽는다. GMS만 포함하며 MOCK, LOCAL, 사전 등록은 포함하지 않는다. 이 로컬 시연용 조회는 최대 31일치 기록을 메모리에서 그룹화한 뒤 페이지를 나눈다.
- summary는 같은 필터의 전체 합계다. items에는 그룹별 key, totals, execution이 들어간다. ARTICLE의 UNSAVED는 기사 ID가 없는 기록을 합친다. 실행 ID나 모델·용도가 없으면 해당 그룹은 UNASSIGNED다.
- attempts는 PENDING을 포함한 전송 시도 수다. failed는 통신·응답 검증 실패 수, pending은 결과 대기 수, retries는 기간 이전까지 포함해 동일 작업의 선행 전송이 있는 시도 수다. 공급자 수신 여부와 실제 청구를 보장하지 않는다.
- 전송 전 차단은 배치 종료일에 blocked로, 호출이 한 번도 없었던 그 외 배치 실패는 beforeDispatchFailures로 센다. 모델·용도·기사 ID를 알 수 없는 이력은 해당 조건을 지정하면 제외한다. 아직 배치 ID도 없는 요청 거절은 집계할 수 없다.
- 토큰·장수는 확인된 값의 소계이고, 전부 모르면 null이다. costs는 금액 단위별 산정 가능 소계다. 소수 정밀도를 보존하는 문자열이며 명시적인 0도 포함한다. unknownCount는 비용 미확인 시도 수다. 예시로 `{"costs":{"CREDIT":"0","USD":"0.00125"},"unknownCount":2}`에는 금액 미확인 2건이 더 있다.
- executionId를 지정하면 기간에 해당 실행 기록이 있을 때 최상위 execution에 한도가 나온다. 별도 지정 없이 EXECUTION으로 묶으면 각 행의 execution에 나온다. 조회 필터와 페이지가 한도 계산에 영향을 주지 않는다.
- used는 해당 실행의 시도 수다. remaining은 같은 생성 요청의 재개 이력까지 반영해 이미 사용한 대본과 컷을 뺀 잔여 자리다. 미수신을 확인한 시도는 이력에만 남는다. 차단 중에도 남은 자리가 있을 수 있다. 팀 잔액이나 전송 허가로 사용하지 않는다. calls는 해당 실행의 대본과 본편 컷별 결과다.

### 빈 결과 예시

```json
{
  "groupBy": "DAY",
  "summary": {
    "attempts": 0, "failed": 0, "pending": 0, "retries": 0, "blocked": 0, "beforeDispatchFailures": 0,
    "inputTokens": null, "outputTokens": null, "totalTokens": null, "images": null, "costs": {}, "unknownCount": 0
  },
  "execution": null, "items": [], "page": 0, "size": 20, "totalElements": 0, "hasNext": false
}
```

### 차단된 실행의 응답 일부

```json
{
  "execution": {
    "executionId": "17",
    "storyboard": {"allowed": 1, "used": 0, "remaining": 1},
    "images": {"allowed": 4, "used": 0, "remaining": 4},
    "blockedReason": "CREDIT_UNVERIFIED",
    "calls": []
  }
}
```

이 경우 summary.blocked는 1, attempts와 unknownCount는 0이다. 실행 차단과 별개로 전송 결과에 확인이 필요하면 REVIEW_REQUIRED 또는 INVALID_RESPONSE가 표시될 수 있다. 구체적인 검증은 [AdminUsageApiTest](../backend/src/test/java/io/newstoon/seed/AdminUsageApiTest.java)에 있다.
