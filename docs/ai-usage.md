# GMS 호출 기록과 기사별 예상 비용

관리자가 승인된 시연을 실행하면 대본 요청 한 번으로 본문과 사용량을 읽는다. [실행 정책](../backend/src/main/java/io/newstoon/ai/GenerationPolicy.java)은 외부 전송을 결정하고 [기록 서비스](../backend/src/main/java/io/newstoon/ai/AiUsageRecorder.java)는 전송 시도와 결과를 저장한다. 기본 개발 모드에서는 키와 외부 요청이 필요 없다.

## 기록 시점

1. 기사·프리셋·인증·설정·입력 한도를 검증한다. 제외된 기사, 입력 초과, 모의 실행, 로컬 처리, 사전 제작물과 캐시 적중은 GMS 사용량에 넣지 않는다.
2. 전송 직전 `AiUsage.begin`이 [ai_usage](../backend/src/main/resources/db/schema-h2.sql)에 `PENDING` 한 행과 해당 시점의 단가를 남긴다. 중복된 시도는 거절한다. 기록을 시작할 수 없으면 전송을 중단한다.
3. Spring AI의 `chatResponse()`에서 응답 모델, 입력·출력·합계 토큰 수와 대본을 읽는다. 대본 검증을 통과하면 `SUCCESS`, JSON·규격 검증 실패는 `INVALID_RESPONSE`로 확정한다. 두 경우 모두 응답에서 얻은 사용량을 유지한다.
4. 통신 실패와 타임아웃은 `REQUEST_FAILED`로 남긴다. 공급자 수신 여부가 불명확할 수 있다. 중단으로 결과가 없는 `PENDING`도 마찬가지다. 두 상태 모두 자동 재전송하지 않는다.

시작과 결과 확정은 각각 `REQUIRES_NEW`로 커밋한다. 기사 저장이 취소돼도 사용량은 남는다. 자격 증명, 프롬프트, 기사 본문, 질의, 응답 원문과 예외 메시지는 테이블에 저장하지 않는다.

## 배치 및 이미지 연동

| 값 | 사용 방법 |
| --- | --- |
| `generation_request_id` | 기사 한 건의 생성 요청 UUID. 기본값은 새 UUID이며 재실행 시 원 요청 ID를 넘긴다. |
| `batch_execution_id` | 실제 배치 실행 ID. 새 실행은 새 ID를 사용한다. 배치 밖에서는 비울 수 있다. |
| `operation_id` | 생성 요청 ID, 용도와 이미지 컷 번호로 만든다. 같은 작업의 재시도는 이 값이 같다. |
| `attempt_id` | 각 전송 시도 UUID. 같은 이벤트를 다시 처리할 때 그대로 사용한다. 실제 재시도에만 새 값을 발급한다. |
| `source_provider`, `source_article_key`, `source_revision` | 기사 저장 전에도 원문과 정정 차수를 구분한다. Global Voices는 차수가 없을 수 있다. |

- #9·#17에서 `policy.start(mode, new AiUsage.Generation(requestId, executionId))`로 연다. 정정은 대본 요청 시 기존 기사 ID를 연결한다. 신규 기사는 게시 트랜잭션에서 `mapper.linkArticle(requestId, articleId)`를 호출한다. 공급원·키·차수가 일치할 때만 연결하며, 게시에 실패하면 연결도 취소된다.
- #8에서는 [공통 규격](../backend/src/main/java/io/newstoon/ai/AiUsage.java)의 `Call(IMAGE, model, cutNo, size, quality)`와 `Attempt.create(run.generation(), article, call)`을 쓴다. 전송 시점에 `begin`이 참일 때만 한 번 호출한다. `finish`에는 같은 시도와 응답 사용량, 확인된 이미지 장수를 전달한다. 한도 초과와 재시작 중복 전송 차단은 #55에서 처리한다.
- 문답·임베딩은 기록 형식과 단가 계산만 공유한다. 일반 사용자 요청에 GMS 호출을 연결하지 않는다.

## 금액을 읽는 방법

[호환표](gms-compatibility.md)에서 확인한 요청 모델별 단가를 [AiPricing](../backend/src/main/java/io/newstoon/ai/AiPricing.java)에서 관리한다. 가격이 바뀌면 버전도 바꾼다. 각 전송이 시작될 때 단가·버전·단위·통화를 저장하므로 뒤에 받은 결과와 과거 합계에 새 가격을 적용하지 않는다.

- `TOKEN`은 입력과 출력 단가를 따로 곱한다. 합계 토큰은 대조에만 쓰며 임베딩은 입력만 계산한다. `IMAGE`는 장당 단가가 확인된 경우만 사용한다. 현재 GMS 이미지 단가는 토큰 기준이다.
- 단가나 필요한 사용량을 모르거나 응답 모델명이 요청 모델명과 다르면 `UNKNOWN`과 `NULL`을 저장한다. 명시된 0토큰은 단가가 있을 때 `ESTIMATED`와 0으로 기록한다. 예상액과 실제 차감액은 다를 수 있다.
- [조회 매퍼](../backend/src/main/java/io/newstoon/ai/AiUsageMapper.java)는 기사별로 차수·용도·통화를, 생성 요청별로 배치 실행·통화를 나눠 집계한다. `attempts`는 실패와 미확정 시도를 포함한다. `knownCost`는 산정 가능한 소계다. `unknownCount`가 0인지 함께 확인한다.

## 로컬 검증

`backend/`에서 실행한다. H2 메모리 DB와 루프백 서버만 사용한다. 이미지와 재시도는 합성 기록으로 검증한다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=AiUsage*Test,AiPricingTest,AiTextClientTest" test
```

예시 단가에서 대본 입력 17토큰과 출력 9토큰은 0.212 Credit이다. 이미지 한 장당 입력 3토큰과 출력 5토큰을 가정하면 네 장과 대본 한 건의 소계는 7.172 Credit이다. 실패한 네 번째 컷을 한 번 더 요청하면 재실행에 1.74 Credit이 별도로 기록된다. 이 수치는 합성 입력으로 계산한 검증용 예시다.
