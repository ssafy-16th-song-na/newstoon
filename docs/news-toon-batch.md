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
| `storyboard` | 정책브리핑과 Global Voices 모두 서버에서 선택한 화풍과 인물을 사용한다. 원문 근거와 기승전결 네 컷을 검증한다. |
| `images` | [이미지 처리](#본편-이미지-생성과-조회)를 통해 본편 1~4번만 순서대로 만든다. 표지와 참고문헌은 생성하지 않는다. 실패한 컷에서 멈춘다. |
| `publish` | MOCK은 격리된 결과의 폴더 ID만 남긴다. GMS는 [공개 서비스](../backend/src/main/java/io/newstoon/persistence/NewsToonPublisher.java)에서 네 장을 다시 확인하고 원문, 뉴스툰, 네 컷, 실행 ID와 사용량의 기사 연결을 한 트랜잭션에서 반영한다. 원래 정정 차수가 바뀌었으면 게시를 취소하고 새 미게시 파일만 정리한다. |

## 화풍 선택

백엔드 시작 시 환경 변수 `NEWSTOON_BATCH_ARTWORK`로 [화풍과 인물](comic-generation/README.md#캐릭터와-화풍-선택)을 정한다. 기본값은 `TORI_CLAY`(토리·곰이)다. 낙서 만화는 `DOOLY_DOUNER`(둘리·도우너), 손그림 웹툰은 `HAND_DRAWN`(도윤·서윤), 심슨풍 시트콤은 `YELLOW_SITCOM`(준·루비)을 지정한다. MOCK은 모의 이미지를 사용한다.

신규 실행은 선택한 키를 작업 파라미터 `artwork`에 저장한다. 재시도는 최초 실행의 키를 이어받는다. 이 키가 없는 예전 실행을 재개할 때는 정책브리핑의 `EDITORIAL`과 민지·시장 상인, Global Voices의 `RETRO_COMIC`과 밤이를 그대로 사용한다. 이미 공개된 네 컷과 사전 등록 변형은 다시 생성하지 않는다.

## 실행 이력 읽기

`JobRepository.getJobExecution(executionId)`에서 `getJobParameters()`, `getStepExecutions()`, `getExecutionContext()`를 읽는다. [관리자 배치 이력 API](api/admin-console.md#배치-실행-이력)는 이 중 화면에 필요한 상태와 건수만 반환한다.

- 기본 파라미터는 `provider`, `date`, `mode`, `requestId`다. 수동 실행에서는 선택한 `clientRequestId`, 재실행에서는 `previousExecutionId`, `rootExecutionId`를 추가한다. 국내는 해당 날짜를 조회하고 해외는 현재 RSS를 읽는다. 인증키·원문·대본은 파라미터와 실행 컨텍스트에 저장하지 않는다.
- `collected`는 수집 클라이언트가 반환한 기사 수다. `collect`의 읽기 건수는 실제 판정한 수다. `skip.<사유>`는 판정 중 제외된 건수다. 응답 목록이 비었을 때는 `skip.EMPTY_SOURCE=1`을 기록한다. 선택하면 `selection`은 `NEW` 또는 `CORRECTION`이다.
- `result`가 `PUBLISHED`이면 `toonId`와 `newstoon.batch_execution_id`로 게시본을 찾는다. `MOCK_COMPLETED`이면 `mockDirectory`를 확인한다. `NO_CANDIDATE`이면 생성 요청이 없다. 세 결과는 모두 Spring Batch의 `COMPLETED`다.
- `BLOCKED`와 `FAILED`는 Spring Batch의 `FAILED`다. `failedStep`과 `reason`, 컷 번호가 확인되면 `failedCut`을 남긴다. `attempts`는 해당 실행의 전송 시도 수다. GMS의 `completedCuts`는 이전 실행의 재사용분과 [현재 실행에서 검증에 성공한 이미지 수](ai-usage.md)를 합친 값이다. 실제 게시 여부는 `result`로 확인한다.

## 관리자 시연 연결

`run(provider, date, mode)`는 새 생성 요청을 시작한다. 모드가 `null`이면 MOCK이다. 웹 요청은 [관리자 실행 API](api/admin-console.md#배치-실행-요청)에서 인증된 관리자 컨텍스트를 비동기 작업에 전달한다. `Mode.GMS`를 명시해야 실수집과 모델 호출이 가능하다. 국내는 정책뉴스 인증키가 필요하다. [서버 설정](gms-compatibility.md)과 [실행 한도](ai-usage.md#실행별-한도와-차단-사유)를 함께 확인한다. `NEWSTOON_BATCH_IMAGE_SIZE`와 `NEWSTOON_BATCH_IMAGE_QUALITY` 기본값은 모의 검증에 사용한 `1024x1536`, `low`다. 실제 사용 전에 공급자 지원 여부와 서버 허용 목록을 확인한다.

실패하면 자동 재시도, 다른 모델 전환, 사전 제작물 대체를 하지 않는다. 같은 Job 인스턴스의 재시작도 막는다. [명시적 재실행](api/admin-console.md#배치-실행-요청)은 새 실행 ID를 발급하고 원래 생성 요청 UUID와 성공한 결과를 재사용한다. 미확정 전송은 관리자가 공급자의 미수신을 확인한 뒤에만 다시 요청할 수 있다.

[통합 테스트](../backend/src/test/java/io/newstoon/batch/NewsToonCreateJobTest.java)는 고정 기사와 루프백 모델 서버로 양쪽 공급원, 제외·중복, 정정 성공·실패·지연, 실행 중 허용 철회와 호출 수를 검증한다. 실제 GMS 과금과 실시간 기사 수집은 수행하지 않는다.

## 본편 이미지 생성과 조회

### 배치에서 사용하기

[대본 생성기](../backend/src/main/java/io/newstoon/storyboard/StoryboardGenerator.java)와 [이미지 서비스](../backend/src/main/java/io/newstoon/image/PanelImages.java)에 같은 실행 객체를 전달한다. 아래 예시는 배치 내부의 호출 순서다.

```java
var document = storyboardGenerator.generate(run, decision, styleKey, characterIds);
var stored = panelImages.generate(run, document, size, quality);
```

- **MOCK**은 `GenerationPolicy.Run.mock()`으로 시작하고 크기와 품질에 `null`을 넘긴다. 컷 순서를 구분할 수 있는 고정 그림 4장을 `mock/<generationId>/`에 저장한다. 외부 호출과 사용량 기록이 없고 `stored.imageUrls()`는 빈 목록이다. 피드에 등록하지 않는다.
- **GMS**는 관리자 요청으로 승인한 `Run`과 해당 실행이 반환한 대본 객체를 그대로 사용한다. [서버 설정](gms-compatibility.md)에 허용한 크기와 품질을 넘긴다. 원문 근거, 대사, 표지와 출처 슬라이드는 이미지 요청에 넣지 않는다. [장면 템플릿](comic-generation/panel-image.prompt.md)의 첫 블록에 공통 배경과 화풍, 해당 컷의 등장인물 외형과 행동을 넣는다. 참조 파일 첨부는 지원하지 않아 참조 키가 필요한 컷이 있으면 첫 이미지 전송 전에 중단한다.
- **사전 제작본**은 [로컬 등록 명령](seed-import.md)에서 `NewsToonPublisher.publishPrepared`에 1~4번 JPEG 바이트를 순서대로 넘긴다. 모델 호출이나 재인코딩 없이 동일한 저장 검사를 통과해야 한다.

### 비용과 실패 처리

이미지 요청은 `POST /images/generations`에 `model`, `prompt`, `size`, `quality`, `n=1`을 보낸다. [원화가 있는 둘리·도우너 배치](comic-generation/README.md#둘리와-도우너-원화-사용)는 같은 필드에 `image`를 추가해 `POST /images/edits`로 multipart 요청을 보낸다. 재개 시에는 실행 컨텍스트의 `referenceSha256`을 대조한다. 원화의 경로와 내용은 실행 컨텍스트에 저장하지 않는다.

1번부터 4번까지 순차 처리한다. `data`에 한 장의 `b64_json`이 필요하다. 응답 본문 한도는 18 MiB다. 외부 URL 다운로드, 리디렉션, 실패 시 대체 이미지와 자동 재전송은 허용하지 않는다. 실제 GMS가 허용하는 크기·품질·응답 형태와 그림의 일관성은 과금 시연 전에 별도로 확인한다.

각 전송 전후로 [사용량](ai-usage.md)을 기록한다. 잘못된 그림이라도 응답에서 받은 토큰은 남기고 알 수 없는 비용은 미확인으로 둔다. 전송·파일 오류는 `PanelException.reason()`과 `cutNo()`로 구분한다. 0은 묶음 준비나 확정 실패다. 예를 들어 3번 컷이 손상되면 처음 두 장을 정리하고 4번을 요청하지 않는다. 같은 실행에서 생성을 다시 시작할 수 없다. 재시작 후에도 [실행 기록](ai-usage.md#실행별-한도와-차단-사유)으로 중복 전송을 막는다. 실패한 실행의 검증 완료분은 H2에 별도로 보관하고 [관리자 재실행](api/admin-console.md#배치-실행-요청)에서 재사용한다.

### 저장과 공개

1. 원본 PNG·JPEG는 최대 12 MiB, 1,200만 픽셀, 높이 4,096px, 가로세로 비율 1:1에서 1:2까지 허용한다. 장면을 자르지 않고 전체를 맞춘다. 남은 세로 공간은 위 25, 아래 15의 비율로 배분한다. JPEG 품질은 0.88에서 시작해 용량이 넘으면 로컬에서만 0.82, 0.76, 0.70 순서로 낮춘다.
2. `NEWSTOON_UPLOAD_ROOT`의 기본값은 서버 작업 디렉터리 기준 `./uploads`다. 서버 전용 폴더를 사용한다. `.staging` 아래에서 4장 모두 **불투명 sRGB JPEG, 1080×1920, 각각 1,572,864바이트 이하**인지 디코딩해 검사한다. 완성된 폴더를 같은 파일시스템에서 한 번에 옮긴다. 기존 생성본을 덮어쓰지 않는다.
3. GMS와 사전 제작본은 `/images/toons/<generationId>/01.jpg`부터 `04.jpg`까지 상대 URL을 반환한다. 파일 묶음 ID는 사용량의 생성 요청 ID와 별개다. 배치(#9) 또는 사전 제작 등록 명령이 대본과 URL 네 개를 같은 뉴스툰으로 DB에 저장해야 조회할 수 있다. 파일만 남은 경우에는 공개되지 않는다.
4. `GET /images/toons/<generationId>/01.jpg`는 DB에서 같은 뉴스툰의 컷 순서와 URL을 대조하고 디스크의 네 파일을 검사한다. 통과하면 요청한 JPEG만 반환한다. 미게시, 누락, 손상, 허용되지 않은 파일명은 404다. 로컬 시연에서는 한 장을 요청할 때도 전체 묶음을 확인한다.

### 로컬 검증

`backend/`에서 JDK 21로 실행한다. 테스트는 루프백 HTTP 서버, 임시 폴더와 H2를 사용한다. 실제 키는 필요 없다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=Panel*Test,GenerationPolicyTest,StoryboardGeneratorTest" test
```

## 생성 전 기사 판정

수집한 `Article`을 [ArticleEligibility](../backend/src/main/java/io/newstoon/collection/ArticleEligibility.java)의 `evaluate(article)`에 넘깁니다. 대본과 이미지를 생성하기 전에 [판정 결과](../backend/src/main/java/io/newstoon/collection/ArticleDecision.java)를 확인하세요.

| 결과 | 처리 방법 |
| --- | --- |
| `NewArticle` | 이용 조건이 확인된 신규 기사입니다. 반환된 `article()`에 라이선스 정보가 들어 있습니다. |
| `Correction` | 정책기사의 수정 차수가 증가했습니다. 새 컷 저장 시 기존 기사 ID와 이전 수정 차수를 다시 확인할 수 있도록 함께 반환합니다. |
| `Skipped` | 생성하지 않습니다. `reason()`과 로그에 전재(`REPRINT`), 이용 조건 미확인(`UNVERIFIED_LICENSE`), 원문 조회 실패(`SOURCE_UNAVAILABLE`), 출처·차수 오류(`INVALID_SOURCE`, `INVALID_REVISION`), 중복(`DUPLICATE`), 이전 차수(`OUTDATED_REVISION`)를 구분합니다. |

- 정책브리핑은 [공공누리 제1유형](https://www.kogl.or.kr/info/licenseType1.do)만 대상으로 삼습니다. 같은 `NewsItemId`의 `ModifyId`는 숫자로 비교합니다.
- [Global Voices 이용 가이드](https://globalvoices.org/about/global-voices-attribution-policy/)에 따라 자체 기사 여부를 확인합니다. 신규 후보는 개별 원문을 조회해 대표 URL, 제목, 작성자, 미디어를 제외한 본문, 기사 크레딧의 CC BY 3.0 링크를 대조합니다. 전재 안내나 상충하는 조건이 있거나, 페이지 구조가 바뀌어 대조할 수 없으면 제외합니다. 문구와 HTML 구조를 이용하는 자동 검사이므로 새로운 전재 표기 방식이 생기면 규칙과 샘플을 함께 갱신하세요.
- 중복은 DB에 저장된 공급원과 기사 키 조합을 기준으로 판정합니다. 이 단계에서는 DB, 공개본, 캐시를 변경하지 않습니다. 동시에 실행되는 두 작업 간의 중복 저장은 저장 단계의 고유 제약으로 막습니다.

## 정책브리핑 기사 수집

[정책뉴스 API](https://www.data.go.kr/data/15095335/openapi.do)를 사용하는 [PolicyBriefingClient](../backend/src/main/java/io/newstoon/collection/policy/PolicyBriefingClient.java)를 주입받아 `fetch(LocalDate)`를 호출하면 해당 날짜의 `List<Article>`을 반환합니다. 앱 시작 시 외부 요청이나 기사 저장은 실행하지 않습니다.

- `NewsItemId`와 `ModifyId`를 기사 키와 수정 차수로 보관합니다. 발행일은 최초 승인일인 `ApproveDate`를 사용합니다. `MinisterCode`가 비어 있으면 발행처에 ‘대한민국 정책브리핑’을 표시합니다.
- `KoglType`이 `1`인 기사만 반환합니다. HTML 본문은 이미지·영상과 그림 설명을 제외하고 텍스트로 변환합니다.
- `PolicyBriefingException.reason()`으로 키 누락(`MISSING_KEY`), 잘못된 키 인코딩(`INVALID_KEY`), 통신 실패(`REQUEST_FAILED`), HTTP·API 오류(`API_ERROR`), 잘못된 XML·필수 필드(`INVALID_RESPONSE`)를 구분합니다.

일반 `verify`와 CI는 인증키 없이 [XML 샘플](../backend/src/test/resources/policy/response.xml)과 로컬 모의 서버로 검사합니다. 아래 실호출 테스트는 YAML을 읽지 않고 환경변수만 사용합니다. 실제 응답을 확인하려면 공공데이터포털에서 정책뉴스 API 활용을 신청하고, 실행 환경의 `NEWSTOON_POLICY_SERVICE_KEY`에 일반 인증키 또는 인코딩된 인증키를 설정하세요. `backend/`에서 아래 명령으로 [기후에너지환경부 기사](https://www.korea.kr/news/policyNewsView.do?newsId=148977599)를 대조합니다. 인증키와 요청 URL은 저장소나 MR에 남기지 마세요.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=PolicyBriefingLiveIT" test
```

## Global Voices RSS 기사 수집

[GlobalVoicesFeedClient](../backend/src/main/java/io/newstoon/collection/globalvoices/GlobalVoicesFeedClient.java)를 주입받아 `fetch()`를 호출하면 [영문 RSS](https://globalvoices.org/feed/)에 있는 최신 기사를 `List<Article>`로 반환합니다. 별도 인증키는 필요 없습니다. 앱을 시작할 때 자동으로 수집하거나 저장하지 않습니다.

- `guid`가 없거나 공백이면 원문 `link`를 기사 키로 씁니다. `dc:creator`에서 작성자를 읽고, 발행일은 `pubDate`에 적힌 현지 날짜를 사용합니다.
- `content:encoded`에서 미디어, 사진 설명과 RSS 공통 안내를 덜어낸 본문을 읽습니다. 본문에 있는 제휴·전재 안내는 남깁니다. #6에서 이용 조건을 확인하기 전까지 `licenseCode`와 `licenseUrl`은 `null`이므로 수집 결과를 바로 DB에 저장하지 않습니다.
- 제목, 본문, 작성자, 발행일, 원문 링크 중 하나라도 누락되거나 유효하지 않으면 해당 기사를 건너뜁니다. 기사가 한 건도 없는 피드는 빈 목록을 반환합니다. 전체 항목이 유효하지 않거나 XML 형식이 잘못되면 `GlobalVoicesException`이 발생합니다. `reason()`으로 응답 형식 오류(`INVALID_RESPONSE`), 통신 실패(`REQUEST_FAILED`), HTTP 오류(`HTTP_ERROR`)를 구분합니다.

기본 `verify`와 CI는 [RSS 샘플](../backend/src/test/resources/globalvoices/feed.xml)과 로컬 모의 서버를 사용합니다. 실제 피드의 첫 기사와 본문 길이를 확인하려면 `backend/`에서 아래 명령을 실행하세요.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=GlobalVoicesLiveIT" test
```

## 기사 근거를 연결한 한국어 대본 생성

수집·판정을 거친 기사에 [StoryboardGenerator](../backend/src/main/java/io/newstoon/storyboard/StoryboardGenerator.java)를 사용합니다. 아래는 `ArticleEligibility`가 반환한 신규 또는 정정 기사에 프리셋을 지정하는 예입니다.

```java
var run = policy.start(GenerationPolicy.Mode.MOCK);
var document = generator.generate(run, decision, "PASTEL_CUTE", List.of("BAMI", "YEONDU"));
var cut = document.storyboard().cuts().getFirst();
var original = document.evidenceFor(cut);
```

- [화풍과 등장인물](comic-generation/presets.json)은 서버가 선택한 키로 조회합니다. 제외된 기사, 잘못된 화풍, 중복되거나 등록되지 않은 캐릭터는 모델 호출 전에 거절합니다.
- 실행을 생략한 `generator.generate(decision, styleKey, characterIds)`도 기본값은 `MOCK`입니다. 로컬 기사와 고정 문구로 검증용 네 컷을 만듭니다. 외부 전송은 없습니다.
- 본문은 문단별로, 한 줄짜리 본문은 문장별로 나눕니다. 승인된 GMS 실행에서만 [Spring AI ChatClient](https://docs.spring.io/spring-ai/reference/api/chatclient.html)에 [대본 작성 규칙](comic-generation/storyboard.prompt.md)과 근거가 담긴 입력 JSON을 별도 메시지로 보냅니다. 모델이 작성하는 부분은 `storyboard`입니다. 출처와 근거, 이미지 규격은 서버가 결합합니다.
- [JSON 스키마](comic-generation/contract.schema.json)와 서버 검사로 네 컷의 순서, 등장인물과 화자, 한국어 제목·자막, 근거 ID를 확인합니다. 자막과 보조 문구의 아라비아 숫자·백분율은 해당 컷의 근거와 대조합니다. 국내 기사에서는 년·월·일과 원·달러 금액 단위도 비교합니다. 날짜 조합, 신청 조건, 시행 여부와 번역의 의미는 `evidenceFor(cut)`이 돌려주는 원문을 함께 검토하세요.

## 실행 모드

[GenerationPolicy](../backend/src/main/java/io/newstoon/ai/GenerationPolicy.java)는 요청에 모드가 없으면 `MOCK`을 반환합니다. 예약 실행과 기동 시 Job 자동 실행은 꺼져 있습니다. 키만 추가해도 기본 동작은 같습니다.

| 구분 | 동작 |
| --- | --- |
| `MOCK` | 개발·CI 전용입니다. `run.publicationSource()`가 비어 있고 `run.recordsGmsUsage()`가 거짓입니다. 결과를 공개하거나 통계에 넣지 않습니다. |
| `GMS` | 서버가 허용하고 인증된 관리자가 명시적으로 선택해야 합니다. 실행당 대본은 한 번만 전송합니다. 실패하면 대체 생성 없이 중단합니다. |
| `PREGENERATED` | 사전 제작물의 등록 출처입니다. 실행 모드로 받지 않습니다. |
| `LOCAL` | 로컬 모델이 준비될 때까지 `UNSUPPORTED_MODE`로 거절합니다. |

관리자는 [배치 이력 API](api/admin-console.md#배치-실행-이력)에서 `GET /api/admin/batch/executions`로 실행 목록을, `GET /api/admin/batch/executions/{executionId}`로 단계별 진행 상황을 확인할 수 있습니다. 같은 DB로 서버를 다시 켜고 로그인하면 이전 MOCK 이력도 조회할 수 있습니다.

[NewsToonCreateJob](../backend/src/main/java/io/newstoon/batch/NewsToonCreateJob.java)의 `run(provider, date, mode)`는 Spring Batch 실행 ID가 생긴 뒤 권한과 서버 설정을 확인합니다. GMS는 인증된 `ROLE_ADMIN`의 명시적 요청에만 허용합니다. CLI는 MOCK 전용입니다. 웹에서는 [관리자 배치 실행·재실행](api/admin-console.md#배치-실행-요청)의 `POST /api/batch/run`으로 공급원과 모드를 지정합니다. 응답의 `Location`에서 진행 상황을 확인하세요. 키와 원문을 요청 파라미터나 실행 이력에 넣지 마세요.
