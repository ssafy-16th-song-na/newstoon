# 관리자 뉴스툰 배치 실행

[관리자 로그인](auth.md)에서 받은 토큰을 `Authorization: Bearer <accessToken>`으로 보낸다. 두 요청 모두 JSON을 사용한다. 비회원은 401, 일반 회원은 403이다.

## 실행하고 상태 확인하기

웹 서버가 켜진 상태에서 PowerShell의 `$session`에 로그인 응답을 저장한다. 아래 예시는 외부 통신 없이 해외 샘플을 처리한다.

```powershell
$base = 'http://127.0.0.1:8080'
$headers = @{ Authorization = "Bearer $($session.accessToken)" }
$headers['Idempotency-Key'] = [guid]::NewGuid().ToString()
$receipt = Invoke-RestMethod -Method Post -Uri "$base/api/batch/run" -Headers $headers -ContentType 'application/json' -Body '{"provider":"GLOBAL_VOICES"}'
$detail = "$base/api/admin/batch/executions/$($receipt.executionId)"
Invoke-RestMethod -Uri $detail -Headers $headers
```

`POST /api/batch/run`은 `provider`에 `POLICY_BRIEFING` 또는 `GLOBAL_VOICES`를 받는다. 기본 `mode`는 `MOCK`이다. 국내는 한국 시간 기준 요청일을 사용한다. 날짜, 수량, 모델, 주소 등 다른 필드는 400으로 거절한다.

실제 시연은 [서버 설정과 한도](../news-toon-batch.md)를 확인하고 `mode`에 `GMS`를 명시해야 한다. 기사 최대 한 건, 대본 한 번, 본편 네 장까지 크레딧이 소모될 수 있다. 서버에서 허용하지 않으면 모델 호출 없이 상세 결과가 `BLOCKED`로 끝난다.

접수 응답은 202이며 `Location`에 [실행 상세 경로](batch-executions.md)를 반환한다. 아래는 최초 실행 응답 예시다.

```json
{"executionId":"41","rootExecutionId":"41","previousExecutionId":null}
```

- 이 ID로 상세를 다시 조회한다. `STARTING`, `STARTED`, `STOPPING` 동안에만 갱신한다. 게시 성공은 `result=PUBLISHED`로 판단한다.
- 화면은 실행 버튼을 누를 때 UUID를 하나 만들고, 응답 유실이나 중복 클릭 시 같은 `Idempotency-Key` 헤더를 보낸다. 동일한 공급원과 모드면 종료 뒤에도 같은 ID를 반환한다. 다른 조건으로 키를 재사용하면 409 `KEY_CONFLICT`다. 새로운 작업에는 새 UUID를 사용한다.
- 이 헤더가 없어도 뉴스툰 배치 한 건이 진행 중이면 다른 실행은 409 `ALREADY_RUNNING`과 진행 중인 `executionId`를 받는다. 이 동시성 제어는 로컬 서버 한 대와 전용 H2 파일을 전제로 한다.

## 실패 후 이어서 실행하기

`POST /api/batch/executions/{executionId}/retry`에 가장 최근 `FAILED` 실행 ID를 넣는다. 공급원, 날짜, 생성 요청 UUID는 서버가 복원한다. 이전 단계별 결과와 새 실행 이력은 분리한다.

| 상황 | 요청 본문 또는 대응 |
| --- | --- |
| MOCK 실패 | `{}` |
| GMS 설정 문제 해결 후 | `{"mode":"GMS"}` |
| GMS에서 `reviewRequired=true` | 공급자 기록을 대조한다. 수신 여부가 불확실하거나 이미 수신했다면 재요청하지 않는다. **미수신을 확인한 경우에만** `{"mode":"GMS","confirmNotSent":true}`를 보낸다. |
| 실행 41을 재실행한 예 | 202 `{"executionId":"42","rootExecutionId":"41","previousExecutionId":"41"}`. 42가 다시 실패하면 42로 요청한다. |

- 응답 대기 중 서버가 비정상 종료되면 다음 기동에서 중단 이력을 실패로 정리한다. 자동 전송은 없다. `PENDING`과 `REQUEST_FAILED`는 확인 없이 재전송할 수 없다. 확인 시 담당 관리자와 시각을 남기며 이전 결과와 사용량을 유지한다.
- H2의 `generation_checkpoint`에 선택 기사 지문, 검증된 대본과 완료한 JPEG를 비공개로 보관한다. 같은 기사와 이용 조건을 다시 확인하고 완료분을 검증해 재사용한다. 성공하면 임시 자료를 삭제한다. 실패 자료는 재실행을 위해 로컬 DB에 남는다.
- 3번 컷에서 중단됐다면 1·2번은 다시 생성하지 않는다. 재실행 성공 시 `reusedCuts=2`, `completedCuts=4`, 이번 실행의 `attempts=2`다. 기사 변경·누락은 `ARTICLE_CHANGED`, 성공 기록과 저장 자료가 맞지 않으면 `CHECKPOINT_MISSING`으로 중단한다. 새 요청으로 같은 기사·차수를 중복 전송하려 하면 `RETRY_REQUIRED`와 `generation.retryExecutionId`를 확인한다.

## 요청 오류

| HTTP | 코드 | 처리 |
| --- | --- | --- |
| 400 | `INVALID_PARAMETER` | 입력 필드, UUID, 실행 ID 형식을 확인한다. |
| 404 | `EXECUTION_NOT_FOUND` | 실행 목록을 다시 조회한다. |
| 409 | `MODE_MISMATCH`, `CONFIRMATION_MISMATCH` | 원래 모드와 미확정 전송 여부를 대조한다. |
| 409 | `REVIEW_REQUIRED` | 공급자 수신 기록을 확인한다. |
| 409 | `ALREADY_RETRIED` | 응답의 `executionId`로 후속 실행을 조회한다. |
| 409 | `NOT_RETRYABLE` | 다른 작업, 실패가 아닌 실행, 이미 수신한 무효 응답은 재전송할 수 없다. |
