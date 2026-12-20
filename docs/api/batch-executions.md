# 관리자 배치 실행 이력

[관리자 계정으로 로그인](auth.md)한 뒤 `Authorization: Bearer <accessToken>` 헤더를 보낸다. 두 GET 요청은 기존 실행을 조회하며 수집·생성·재시도를 시작하지 않는다.

| 경로 | 응답 |
| --- | --- |
| `GET /api/admin/batch/executions` | 실행 ID 내림차순으로 정렬한 `items`, `page`, `size`, `totalElements`, `hasNext` |
| `GET /api/admin/batch/executions/{executionId}` | 목록의 한 항목과 같은 구조의 JSON 객체 |

목록은 0부터 시작하는 `page`와 1~50 사이의 `size`를 받는다. 기본값은 0과 20이다. `jobName`과 `status`로 필터링할 수 있다. 상태는 Spring Batch의 `STARTING`, `STARTED`, `COMPLETED`, `FAILED`, `STOPPING`, `STOPPED`, `ABANDONED`, `UNKNOWN` 중 하나다. 차단 이력은 `status=FAILED`에서 `result`가 `BLOCKED`인 항목이다.

## 시연 순서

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

## 공통 응답

- `executionId`는 문자열이다. [관리자 실행 API](batch-run.md)로 시작한 뉴스툰의 `rootExecutionId`는 최초 실행, `previousExecutionId`는 직전 실행 ID다. 최초 실행에서 직전 ID는 null이다. 한 작업을 여러 번 실행하면 실행별로 행이 나뉜다. `jobName`은 작업 이름이다. 뉴스툰 생성과 일별 시청 집계를 같은 Spring Batch 저장소에서 읽는다.
- `status`는 실행 상태이고 `result`는 처리 결과다. 별도 처리 결과가 없으면 `status`와 같은 값을 사용한다. `createdAt`, `startedAt`, `endedAt`은 DB에 기록한 서버 로컬 ISO 날짜·시각이다. 시작 또는 종료 전이면 해당 시각이 null이다.
- `steps`는 실제 시작된 단계의 실행 ID 순서다. 각 항목은 `name`, `status`, `startedAt`, `endedAt`, `readCount`, `writeCount`, `filterCount`, `skipCount`, `rollbackCount`를 담는다. `collect`의 `filterCount`가 판정으로 제외한 기사 수다.
- `failure`는 오류가 없으면 null이다. 실패·차단 시 단계 `step`, 사유 `reason`, 확인 가능한 컷 번호 `cut`, 안내 문구 `message`를 제공한다. 원문, 인증키, 예외 본문, 실행 파라미터와 컨텍스트 전체는 전송하지 않는다.
- `generation`은 뉴스툰 생성 전용이다. 통계 집계 등 다른 작업에서는 null이다. 사전 제작 자료 등록은 배치 이력을 만들지 않는다.

## 일별 시청 집계 결과 읽기

[집계 실행 방법](statistics/README.md#일별-배치-실행과-재집계)에 따라 실행한 작업은 `?jobName=dailyViewStatisticsJob`으로 조회한다. 목록과 상세의 `statistics.date`는 한국 시간 기준 시작일이다. 완료하면 `statistics.starts`와 `statistics.finishes`에 해당 실행의 시작과 마무리 도달 건수가 담긴다. 진행 중이거나 실패하면 두 값은 null이다. 다른 종류의 작업에서는 `statistics`가 null이다.

`aggregateViews`의 `writeCount`는 저장한 기사별 집계 행 수다. SQL에서 한 번에 집계하므로 Spring Batch의 항목 단위 `readCount`는 0이다. 예를 들어 기준 표본의 12월 9일을 지연 도달까지 반영한 후 조회하면 시작은 17건, 도달은 9건, 저장은 2행이다.

## 뉴스툰 생성 결과 읽기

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

## 오류와 검증

잘못된 필터나 실행 ID는 400 `INVALID_PARAMETER`, 인증 실패는 401, 일반 회원은 403, 없는 실행 ID는 404 `EXECUTION_NOT_FOUND`다. 빈 목록은 200이다.

`backend/`에서 `.\mvnw.cmd -B -ntp "-Dtest=BatchExecutionApiTest,NewsToonCreateJobTest,FeedApiTest" test`를 실행한다. [HTTP 테스트](../../backend/src/test/java/io/newstoon/batch/BatchExecutionApiTest.java)는 임시 파일 DB 재기동, 권한, 페이지, 집계용 테스트 작업을 확인한다. [생성 테스트](../../backend/src/test/java/io/newstoon/batch/NewsToonCreateJobTest.java)는 로컬 모의 서버에서 전송 대기 중과 실패 후 조회 결과를 비교한다.
