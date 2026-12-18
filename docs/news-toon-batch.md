# 뉴스툰 생성 배치

[NewsToonCreateJob](../backend/src/main/java/io/newstoon/batch/NewsToonCreateJob.java)은 한 번에 한 공급원에서 적격 기사 최대 한 건을 처리한다. Spring Batch의 `JobOperator`로 실행하고 H2의 JDBC `JobRepository`에 실행별 이력을 남긴다. 일반 기동 시 자동 실행과 정기 스케줄은 꺼져 있다.

## 키 없이 실행하기

서버가 같은 H2 파일을 열고 있으면 먼저 종료한다. `backend/`에서 실행한다. Linux와 macOS에서는 `./mvnw`를 사용한다.

```powershell
.\mvnw.cmd -B -ntp verify
java -jar target/newstoon-api-0.1.0-SNAPSHOT.jar --mock-batch=POLICY_BRIEFING
java -jar target/newstoon-api-0.1.0-SNAPSHOT.jar --mock-batch=GLOBAL_VOICES
```

- [국내 기사](../backend/src/main/resources/batch/policy-briefing.json), [해외 기사](../backend/src/main/resources/batch/global-voices.json)와 [해외 이용 조건 확인용 HTML](../backend/src/main/resources/batch/global-voices.html)은 검증용 가상 자료다. 원문 주소를 열거나 공급자에게 전송하지 않는다.
- 기본 출력 예시는 `execution=1 provider=POLICY_BRIEFING mode=MOCK result=MOCK_COMPLETED cuts=4 directory=<UUID>`다. 실행 ID와 폴더는 매번 달라진다. `NEWSTOON_UPLOAD_ROOT` 아래 `mock/<UUID>/01.jpg`부터 `04.jpg`까지 생성한다.
- MOCK은 공개 기사·뉴스툰·사용량을 만들지 않는다. 반복 시 별도 검증 폴더가 생긴다. 실제 피드를 준비할 때는 [사전 등록 명령](seed-import.md)을 별도로 실행한다. 두 명령을 한 번에 실행할 수 없다.

## 네 단계와 결과

| 단계 | 처리와 종료 조건 |
| --- | --- |
| `collect` | 실행 권한, 서버 한도와 이미지 설정을 수집 전에 확인한다. [공급원](../backend/src/main/java/io/newstoon/batch/BatchArticles.java) 응답 순서대로 [기사 이용 조건·중복·정정](../backend/src/main/java/io/newstoon/collection/ArticleEligibility.java)을 판정한다. 첫 적격 기사를 찾으면 멈춘다. 없으면 `NO_CANDIDATE`로 종료한다. |
| `storyboard` | 정책브리핑은 `EDITORIAL`과 민지·시장 상인, Global Voices는 `RETRO_COMIC`과 `BAMI`를 사용한다. 원문 근거와 기승전결 네 컷을 검증한다. |
| `images` | [이미지 처리](panel-images.md)를 통해 본편 1~4번만 순서대로 만든다. 표지와 참고문헌은 생성하지 않는다. 실패한 컷에서 멈춘다. |
| `publish` | MOCK은 격리된 결과의 폴더 ID만 남긴다. GMS는 [공개 서비스](../backend/src/main/java/io/newstoon/persistence/NewsToonPublisher.java)에서 네 장을 다시 확인하고 원문, 뉴스툰, 네 컷, 실행 ID와 사용량의 기사 연결을 한 트랜잭션에서 반영한다. 원래 정정 차수가 바뀌었으면 게시를 취소하고 새 미게시 파일만 정리한다. |

## 실행 이력 읽기

`JobRepository.getJobExecution(executionId)`에서 `getJobParameters()`, `getStepExecutions()`, `getExecutionContext()`를 읽는다. [관리자 배치 이력 API](api/batch-executions.md)는 이 중 화면에 필요한 상태와 건수만 반환한다.

- 기본 파라미터는 `provider`, `date`, `mode`, `requestId`다. 수동 실행에서는 선택한 `clientRequestId`, 재실행에서는 `previousExecutionId`, `rootExecutionId`를 추가한다. 국내는 해당 날짜를 조회하고 해외는 현재 RSS를 읽는다. 인증키·원문·대본은 파라미터와 실행 컨텍스트에 저장하지 않는다.
- `collected`는 수집 클라이언트가 반환한 기사 수다. `collect`의 읽기 건수는 실제 판정한 수다. `skip.<사유>`는 판정 중 제외된 건수다. 응답 목록이 비었을 때는 `skip.EMPTY_SOURCE=1`을 기록한다. 선택하면 `selection`은 `NEW` 또는 `CORRECTION`이다.
- `result`가 `PUBLISHED`이면 `toonId`와 `newstoon.batch_execution_id`로 게시본을 찾는다. `MOCK_COMPLETED`이면 `mockDirectory`를 확인한다. `NO_CANDIDATE`이면 생성 요청이 없다. 세 결과는 모두 Spring Batch의 `COMPLETED`다.
- `BLOCKED`와 `FAILED`는 Spring Batch의 `FAILED`다. `failedStep`과 `reason`, 컷 번호가 확인되면 `failedCut`을 남긴다. `attempts`는 해당 실행의 전송 시도 수다. GMS의 `completedCuts`는 이전 실행의 재사용분과 [현재 실행에서 검증에 성공한 이미지 수](ai-usage.md)를 합친 값이다. 실제 게시 여부는 `result`로 확인한다.

## 관리자 시연 연결

`run(provider, date, mode)`는 새 생성 요청을 시작한다. 모드가 `null`이면 MOCK이다. 웹 요청은 [관리자 실행 API](api/batch-run.md)에서 인증된 관리자 컨텍스트를 비동기 작업에 전달한다. `Mode.GMS`를 명시해야 실수집과 모델 호출이 가능하다. 국내는 정책뉴스 인증키가 필요하다. [서버 설정](gms-compatibility.md)과 [실행 한도](ai-usage.md#실행별-한도와-차단-사유)를 함께 확인한다. `NEWSTOON_BATCH_IMAGE_SIZE`와 `NEWSTOON_BATCH_IMAGE_QUALITY` 기본값은 모의 검증에 사용한 `1024x1536`, `low`다. 실제 사용 전에 공급자 지원 여부와 서버 허용 목록을 확인한다.

실패하면 자동 재시도, 다른 모델 전환, 사전 제작물 대체를 하지 않는다. 같은 Job 인스턴스의 재시작도 막는다. [명시적 재실행](api/batch-run.md)은 새 실행 ID를 발급하고 원래 생성 요청 UUID와 성공한 결과를 재사용한다. 미확정 전송은 관리자가 공급자의 미수신을 확인한 뒤에만 다시 요청할 수 있다.

[통합 테스트](../backend/src/test/java/io/newstoon/batch/NewsToonCreateJobTest.java)는 고정 기사와 루프백 모델 서버로 양쪽 공급원, 제외·중복, 정정 성공·실패·지연, 실행 중 허용 철회와 호출 수를 검증한다. 실제 GMS 과금과 실시간 기사 수집은 수행하지 않는다.
