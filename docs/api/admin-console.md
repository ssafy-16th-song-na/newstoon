# 관리자 배치 콘솔과 API

[서버 연결](#실제-spring-boot-연동) · [실행 요청](#배치-실행-요청) · [이력 조회](#배치-실행-이력)

## 실제 Spring Boot 연동

1. [로컬 실행](../../README.md#로컬-실행)과 [관리자 계정 준비](auth.md#로컬에서-확인하기)를 따른다. Spring Boot는 `127.0.0.1:8080`, Express는 `127.0.0.1:3000`으로 실행한다. 별도 관리자 초기 암호나 최초 설정 화면은 없다.
2. 로그인 창에서 **관리자 로그인**을 선택하거나 [배치 현황](http://127.0.0.1:3000/admin/batch)으로 이동한다. `/admin`도 배치 탭을 연다. [회원 관리](auth.md#관리자-회원-api)는 Spring Boot 회원을 조회한다. `/admin/notices`에서 [공지를 작성하고 게시](notices.md)한다. `/admin/stats`는 기존 로컬 데이터를 유지한다. 독자 인증은 #15에서 연결한다.
3. 정책브리핑 또는 Global Voices를 선택해 **MOCK**으로 수동 실행한다. [실행 ID](#배치-실행-요청)를 받으면 `/admin/batch/{executionId}`를 연다. 새로고침해도 같은 ID를 조회한다. [이력](#배치-실행-이력)의 단계별 기록에서 읽기·쓰기·제외 수와 실패 사유를 확인한다. 실패 필터에는 차단 이력도 포함된다.
4. 진행 중에는 새 실행을 잠그고 2초마다 해당 ID의 상세만 갱신한다. 접수 응답이 유실되면 이력을 먼저 확인한다. 최초 실행의 공급원과 모드별 요청 키를 탭의 `sessionStorage`에 보관해 같은 조건 재요청에 재사용한다. 자동으로 다시 전송하지 않는다.
5. 기본값은 항상 MOCK이다. 관리자 전용 `GET /api/batch/options`는 서버의 GMS 허용 설정과 이미지 옵션을 점검해 `{"gmsEnabled":false}`처럼 가능 여부만 반환한다. 이때 모델이나 수집 API를 호출하지 않는다. 실제 실행은 [서버 설정과 한도](../news-toon-batch.md)에 따라 다시 검사한다. 미수신 확인이 필요한 실패는 공급자 기록을 대조하기 전까지 재요청하지 않는다.

| 결과 | 화면에서 확인할 내용 |
| --- | --- |
| 모의 완료 | 외부 전송 0회, 공개 링크 없음 |
| 적격 기사 없음 | 선별 결과와 제외 사유, 공개 링크 없음 |
| 실행 차단 | 설정·한도 관련 사유와 중단 단계 |
| 실패 | 실패한 단계와 컷, 전송 결과, 재실행 가능 여부 |
| 게시 완료 | GMS 게시 성공과 공개본 ID가 모두 확인된 경우에만 **새 공개본 보기** 표시 |

`/toons/{toonId}`는 [피드 상세](README.md)를 조회해 표지, 본편 4장, 마무리와 출처를 표시한다. 브라우저 뒤로 가기로 실행 상세에 돌아간다. 홈과 릴스도 공개 피드를 사용한다. `pnpm dev:feed`는 예시 데이터를 사용하므로 실제 관리자 작업은 `pnpm dev`에서 진행한다.

## 외부 호출 없는 실패·게시 시연

`frontend/`에서 `pnpm demo:batch`를 실행하고 [시연 전용 화면](http://127.0.0.1:3220/admin/batch)을 연다. 상단에 **화면 테스트 전용**이 표시된다. 독립된 로컬 서버가 관리자 확인, 배치와 공개본까지 고정 응답으로 제공한다. 계정이나 키를 입력하지 않는다. 실제 피드에 게시하지 않으며 이미지 위치에는 번호가 표시된다.

1. 목록에서 모의 완료, 적격 기사 없음, 차단 내역을 각각 연다.
2. 이 시연 서버에서 Global Voices와 GMS를 고르고 수동 실행을 누른다. 기사 최대 1건, 대본 1회, 본편 4장과 크레딧 안내를 확인한다.
3. 실행을 확인하면 이미지 2/4로 시작한다. 12초 안에 새로고침해 실행 ID와 버튼 잠금을 확인한다. 이후 이미지 3컷 실패가 표시된다.
4. 재실행에서 모의 미수신 확인란을 체크하면 확인 버튼이 활성화된다. 새 실행의 이전 ID, 재사용 2장, 4/4와 게시 완료를 확인한다. 새 공개본에서 마지막 출처까지 넘긴다.

## 인증 경계와 자동 검증

[Express 프록시](../../frontend/adminProxy.js)는 독자와 관리자 로그인을 각각 Spring Boot의 `POST /api/auth/login`으로 전달한다. 독자 로그인 경로에서 관리자 계정을 확인하면 403으로 전용 로그인을 안내한다. 관리자 JWT는 Express 메모리에 두고 브라우저는 임의 세션 ID를 담은 HttpOnly·SameSite=Strict 쿠키를 받는다. 관리자 요청은 같은 출처와 전용 헤더를 검사하며 보호 경로에만 Bearer 토큰을 붙인다. 로그아웃, 서버 재시작, 만료나 권한 회수 뒤에는 다시 인증한다. 단일 로컬 서버 시연을 위한 구성이다.

- `frontend/`에서 `pnpm test:batch`로 경로, 세션, 상태 갱신, 중복 접수, 재전송과 공개 링크 조건을 검증한다.
- `backend/`에서 `.\mvnw.cmd -B -ntp "-Dtest=BatchExecutionApiTest,NewsToonCreateJobTest" test`로 조회 권한과 GMS 설정 검사를 검증한다.

## 배치 실행 요청

[관리자 로그인](auth.md)에서 받은 토큰을 `Authorization: Bearer <accessToken>`으로 보낸다. 두 요청 모두 JSON을 사용한다. 비회원은 401, 일반 회원은 403이다.

### 실행하고 상태 확인하기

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

접수 응답은 202이며 `Location`에 [실행 상세 경로](#배치-실행-이력)를 반환한다. 아래는 최초 실행 응답 예시다.

```json
{"executionId":"41","rootExecutionId":"41","previousExecutionId":null}
```

- 이 ID로 상세를 다시 조회한다. `STARTING`, `STARTED`, `STOPPING` 동안에만 갱신한다. 게시 성공은 `result=PUBLISHED`로 판단한다.
- 화면은 실행 버튼을 누를 때 UUID를 하나 만들고, 응답 유실이나 중복 클릭 시 같은 `Idempotency-Key` 헤더를 보낸다. 동일한 공급원과 모드면 종료 뒤에도 같은 ID를 반환한다. 다른 조건으로 키를 재사용하면 409 `KEY_CONFLICT`다. 새로운 작업에는 새 UUID를 사용한다.
- 이 헤더가 없어도 뉴스툰 배치 한 건이 진행 중이면 다른 실행은 409 `ALREADY_RUNNING`과 진행 중인 `executionId`를 받는다. 이 동시성 제어는 로컬 서버 한 대와 전용 H2 파일을 전제로 한다.

### 실패 후 이어서 실행하기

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

### 요청 오류

| HTTP | 코드 | 처리 |
| --- | --- | --- |
| 400 | `INVALID_PARAMETER` | 입력 필드, UUID, 실행 ID 형식을 확인한다. |
| 404 | `EXECUTION_NOT_FOUND` | 실행 목록을 다시 조회한다. |
| 409 | `MODE_MISMATCH`, `CONFIRMATION_MISMATCH` | 원래 모드와 미확정 전송 여부를 대조한다. |
| 409 | `REVIEW_REQUIRED` | 공급자 수신 기록을 확인한다. |
| 409 | `ALREADY_RETRIED` | 응답의 `executionId`로 후속 실행을 조회한다. |
| 409 | `NOT_RETRYABLE` | 다른 작업, 실패가 아닌 실행, 이미 수신한 무효 응답은 재전송할 수 없다. |

## 배치 실행 이력

[관리자 계정으로 로그인](auth.md)한 뒤 `Authorization: Bearer <accessToken>` 헤더를 보낸다. 두 GET 요청은 기존 실행을 조회하며 수집·생성·재시도를 시작하지 않는다.

| 경로 | 응답 |
| --- | --- |
| `GET /api/admin/batch/executions` | 실행 ID 내림차순으로 정렬한 `items`, `page`, `size`, `totalElements`, `hasNext` |
| `GET /api/admin/batch/executions/{executionId}` | 목록의 한 항목과 같은 구조의 JSON 객체 |

목록은 0부터 시작하는 `page`와 1~50 사이의 `size`를 받는다. 기본값은 0과 20이다. `jobName`과 `status`로 필터링할 수 있다. 상태는 Spring Batch의 `STARTING`, `STARTED`, `COMPLETED`, `FAILED`, `STOPPING`, `STOPPED`, `ABANDONED`, `UNKNOWN` 중 하나다. 차단 이력은 `status=FAILED`에서 `result`가 `BLOCKED`인 항목이다.

### 시연 순서

1. [MOCK 실행 방법](../news-toon-batch.md)에 따라 국내 또는 해외 기사를 처리한다. CLI가 출력한 실행 ID를 확인한다.
2. 같은 H2 경로로 웹 서버를 켠다. [인증 API](auth.md)의 로그인 응답을 PowerShell 변수 `$session`에 저장한다. 서버를 다시 켰다면 관리자 계정으로 다시 로그인한다.
3. 아래 명령으로 최신 뉴스툰 생성 이력과 개별 실행을 확인한다. 화면에서는 목록에서 선택한 `executionId`를 보관하고 실행 중인 동안 해당 상세만 갱신한다.

```powershell
$base = 'http://127.0.0.1:8080/api/admin/batch/executions'
$headers = @{ Authorization = "Bearer $($session.accessToken)" }
$page = Invoke-RestMethod -Uri "${base}?jobName=newsToonCreateJob&size=10" -Headers $headers
$page.items | Select-Object executionId, jobName, status, result, startedAt, endedAt
if ($page.items.Count -gt 0) {
    $id = $page.items[0].executionId
    $run = Invoke-RestMethod -Uri "$base/$id" -Headers $headers
    $run.steps | Format-Table
    $run.generation
    $run.failure
}
```

### 공통 응답

- `executionId`는 문자열이다. [관리자 실행 API](#배치-실행-요청)로 시작한 뉴스툰의 `rootExecutionId`는 최초 실행, `previousExecutionId`는 직전 실행 ID다. 최초 실행에서 직전 ID는 null이다. 한 작업을 여러 번 실행하면 실행별로 행이 나뉜다. `jobName`은 작업 이름이다. 뉴스툰 생성과 일별 시청 집계를 같은 Spring Batch 저장소에서 읽는다.
- `status`는 실행 상태이고 `result`는 처리 결과다. 별도 처리 결과가 없으면 `status`와 같은 값을 사용한다. `createdAt`, `startedAt`, `endedAt`은 DB에 기록한 서버 로컬 ISO 날짜·시각이다. 시작 또는 종료 전이면 해당 시각이 null이다.
- `steps`는 실제 시작된 단계의 실행 ID 순서다. 각 항목은 `name`, `status`, `startedAt`, `endedAt`, `readCount`, `writeCount`, `filterCount`, `skipCount`, `rollbackCount`를 담는다. `collect`의 `filterCount`가 판정으로 제외한 기사 수다.
- `failure`는 오류가 없으면 null이다. 실패·차단 시 단계 `step`, 사유 `reason`, 확인 가능한 컷 번호 `cut`, 안내 문구 `message`를 제공한다. 원문, 인증키, 예외 본문, 실행 파라미터와 컨텍스트 전체는 전송하지 않는다.
- `generation`은 뉴스툰 생성 전용이다. 통계 집계 등 다른 작업에서는 null이다. 사전 제작 자료 등록은 배치 이력을 만들지 않는다.

### 일별 시청 집계 결과 읽기

[집계 실행 방법](statistics/README.md#일별-배치-실행과-재집계)에 따라 실행한 작업은 `?jobName=dailyViewStatisticsJob`으로 조회한다. 목록과 상세의 `statistics.date`는 한국 시간 기준 시작일이다. 완료하면 `statistics.starts`와 `statistics.finishes`에 해당 실행의 시작과 마무리 도달 건수가 담긴다. 진행 중이거나 실패하면 두 값은 null이다. 다른 종류의 작업에서는 `statistics`가 null이다.

`aggregateViews`의 `writeCount`는 저장한 기사별 집계 행 수다. SQL에서 한 번에 집계하므로 Spring Batch의 항목 단위 `readCount`는 0이다. 예를 들어 기준 표본의 12월 9일을 지연 도달까지 반영한 후 조회하면 시작은 17건, 도달은 9건, 저장은 2행이다.

### 뉴스툰 생성 결과 읽기

| `status` | `result` | 의미 |
| --- | --- | --- |
| STARTED | STARTED | 처리 중이다. 컷 진행률은 `generation.completedCuts`로 표시한다. |
| COMPLETED | MOCK_COMPLETED | 격리된 검증을 마쳤다. 공개본과 GMS 전송 기록은 없다. |
| COMPLETED | PUBLISHED | 이 실행에서 실제 게시했다. `generation.toonId`로 피드 상세를 연다. |
| COMPLETED | NO_CANDIDATE | 적격 기사가 없어 생성 호출 없이 끝났다. |
| FAILED | BLOCKED | 권한·설정·입력량·호출 한도 등으로 중단했다. 앞서 전송한 기록은 남는다. |
| FAILED | FAILED | 수집·대본·이미지·게시 중 실패했다. 실패한 실행에서는 새 공개본이 생기지 않는다. |

`generation`에서 `mode`와 `provider`는 실행 시 선택한 모드와 공급원이다. `collected`는 수집한 기사 수이며 수집 전이면 null이다. `selection`은 신규 `NEW`, 정정 `CORRECTION`, 미선정 null이다. `skipped`는 제외 사유별 건수다. 예를 들어 `{"DUPLICATE":2}`는 중복 기사 두 건을 뜻한다. 빈 응답은 `{"EMPTY_SOURCE":1}`로 표시한다.

- `storyboardStatus`는 대본 단계의 상태이며 단계가 시작되지 않았으면 null이다.
- `completedCuts`는 0~4다. MOCK은 검증 후 임시 저장한 장수, GMS는 이전 실행에서 재사용한 `reusedCuts`와 현재 실행의 이미지 검증 성공 수를 합친 값이다. 실패 후 `reviewRequired`가 참이면 재실행 전에 공급자 수신 기록을 확인한다. `RETRY_REQUIRED`이면 `retryExecutionId`로 같은 기사와 연결된 실행을 조회한다. `calls`는 현재 실행의 전송별 `purpose`, `cutNo`, `outcome`만 담고 `attempts`는 대기·실패를 포함한 전송 시도 수다.
- 세 번째 컷 응답을 기다릴 때는 대본 한 번과 이미지 세 번을 합쳐 `attempts=4`, `completedCuts=2`다. 세 번째 전송이 실패하면 `failure.cut=3`이 되고 완료 수는 그대로다.
- `validationStatus`는 이미지 묶음 기준으로 `NOT_STARTED`, `IN_PROGRESS`, `INCOMPLETE`, `FAILED`, `PASSED`를 사용한다. 네 장의 검증에 성공해도 게시가 실패할 수 있다. 해당 실행의 게시 성공은 `published`로 확인한다.

### 오류와 검증

잘못된 필터나 실행 ID는 400 `INVALID_PARAMETER`, 인증 실패는 401, 일반 회원은 403, 없는 실행 ID는 404 `EXECUTION_NOT_FOUND`다. 빈 목록은 200이다.

`backend/`에서 `.\mvnw.cmd -B -ntp "-Dtest=BatchExecutionApiTest,NewsToonCreateJobTest,FeedApiTest" test`를 실행한다. [HTTP 테스트](../../backend/src/test/java/io/newstoon/batch/BatchExecutionApiTest.java)는 임시 파일 DB 재기동, 권한, 페이지, 집계용 테스트 작업을 확인한다. [생성 테스트](../../backend/src/test/java/io/newstoon/batch/NewsToonCreateJobTest.java)는 로컬 모의 서버에서 전송 대기 중과 실패 후 조회 결과를 비교한다.
