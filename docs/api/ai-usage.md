# 관리자 GMS 사용량

`GET /api/admin/ai/usage?from=2026-12-09&to=2026-12-10&groupBy=EXECUTION`

관리자 인증이 필요하다. 미인증은 401, 일반 회원은 403, 잘못된 값·중복·미지원 파라미터는 400이다. 조회는 외부 모델을 호출하지 않는다. [사용량 기록과 재개 정책](../ai-usage.md)을 따른다.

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

## 빈 결과 예시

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

## 차단된 실행의 응답 일부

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

이 경우 summary.blocked는 1, attempts와 unknownCount는 0이다. 실행 차단과 별개로 전송 결과에 확인이 필요하면 REVIEW_REQUIRED 또는 INVALID_RESPONSE가 표시될 수 있다. 구체적인 검증은 [AdminUsageApiTest](../../backend/src/test/java/io/newstoon/seed/AdminUsageApiTest.java)에 있다.
