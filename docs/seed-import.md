# 사전 제작 뉴스툰 로컬 등록

일반적인 설치는 [팀 11편 등록](../README.md#팀-테스트-데이터-11편) 또는 [시연 전용 복원](../README.md#시연-환경-한-번에-준비하기)을 따른다. 아래 절차는 원본 자료의 제작, 부분 등록과 오류 재현에 사용한다.

정책브리핑과 Global Voices 기사를 기사별로 검증해 H2와 로컬 업로드 폴더에 저장한다. GMS 키, 정책브리핑 인증키, 수집 API와 웹 서버 없이 실행한다. 등록한 작품의 생성 출처는 `PREGENERATED`다. 이 명령은 Spring Batch 실행, AI 사용량, 조회수 증가나 시청 이벤트를 만들지 않는다.

## 국내외 한 건씩 재현하기

JDK 21과 PowerShell에서 저장소의 `backend/`로 이동한다. 다음 테스트는 [합성 예시 생성 코드](../backend/src/test/java/io/newstoon/seed/SeedExample.java)로 기사·대본과 도형 JPEG 8장을 만든다. 기사 본문과 해외 크레딧 HTML은 검증용 예시다. 실제 공개 자료로 쓰지 않는다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=SeedImporterTest#importBothTwice" "-Dnewstoon.seed.example=true" package
```

로그의 `EXAMPLE_SEED=target\seed-example-...`에서 등호 뒤 경로를 복사해 아래 `$seed`에 넣는다. 같은 경로로 두 번 실행한다. 예시 폴더 옆에 별도 H2 파일과 업로드 폴더를 두므로 기존 시연 데이터와 섞이지 않는다.

```powershell
$seed = 'target/seed-example-여기에번호'
$jar = 'target/newstoon-api-0.1.0-SNAPSHOT.jar'
foreach ($run in 1, 2) {
    java -jar $jar "--import-seed=$seed" "--NEWSTOON_DB_PATH=./$seed-db/newstoon" "--NEWSTOON_UPLOAD_ROOT=$seed-uploads"
    if ($LASTEXITCODE) { throw "등록 실패 ($run)" }
}
```

| 실행 | 신규 | 정정 | 건너뜀 | 실패 | DB 기사 / 뉴스툰 / 컷 |
| --- | ---: | ---: | ---: | ---: | --- |
| 빈 DB | 2 | 0 | 0 | 0 | 2 / 2 / 8 |
| 같은 폴더 재등록 | 0 | 0 | 2 | 0 | 2 / 2 / 8 |

예시와 검증 DB는 `target/`에 있어 Maven `clean` 시 사라진다. 실제 제작 자료는 이 폴더에 넣지 않는다.

## 시연용 20편 복원과 검수

2026-12-20에 검수한 #61 시연본은 정책브리핑 19편과 Global Voices 1편으로 구성된다. 정책 4편, 경제 4편, IT 5편, 사회 6편, 해외 1편이다. 네 컷씩 총 80장이며 원문 덤프, 생성 이미지, H2 파일과 인증값은 Git에 포함하지 않는다. 이 자료는 별도 전달받은 로컬 시드가 있어야 복원할 수 있다. 시드가 없으면 위의 합성 예시로 등록 절차만 확인한다.

### 실행 순서

1. 시연 폴더에서 `catalog.html`을 열어 제목·네 컷·대사·원문 링크를 확인한다. 이 파일과 `seed/`의 상대 경로를 유지한다. `review.md`에 컷별 근거 ID와 이용 조건이 있다.
2. JDK 21에서 `backend/`로 이동해 아래 명령을 실행한다. 입력 경로로 시연 폴더의 절대 경로를 지정한다. 새 임시 폴더에 검증 DB와 업로드 폴더를 함께 만든다. 기존 시연 DB를 삭제할 필요가 없다.

```powershell
.\mvnw.cmd -B -ntp package
if ($LASTEXITCODE) { throw '백엔드 빌드 실패' }
$demo = (Resolve-Path -LiteralPath (Read-Host '시연 폴더의 절대 경로')).Path
$seed = Join-Path $demo 'seed'
$root = (New-Item -ItemType Directory -Path ('target/demo-' + [guid]::NewGuid().ToString('N'))).FullName
$jar = 'target/newstoon-api-0.1.0-SNAPSHOT.jar'
$paths = @("--NEWSTOON_DB_PATH=$root/db/news", "--NEWSTOON_UPLOAD_ROOT=$root/uploads",
           '--NEWSTOON_GMS_ENABLED=false', '--NEWSTOON_VARIANT_LOCAL_PORT=0')
foreach ($pass in 1, 2) {
    java -jar $jar "--import-seed=$seed" @paths
    if ($LASTEXITCODE) { throw "시드 등록 실패 ($pass)" }
}
(Get-ChildItem -LiteralPath "$root/uploads" -Recurse -File -Filter '*.jpg').Count
java -jar $jar --server.address=127.0.0.1 @paths
```

3. 첫 등록은 신규 20건, 같은 자료의 두 번째 등록은 건너뜀 20건이다. 두 번 모두 실패·정정은 0건이고 JPEG 수는 80장이다. 위 임시 폴더는 Maven clean 시 사라진다. 장기 보관은 외부 시드와 별도 경로에 한다.
4. 다른 터미널의 시연 폴더에서 Node.js 24로 `node verify.mjs`를 실행한다. 로컬 피드가 반환한 20편의 출처·이용 조건·대사와 이미지 80장의 바이트를 대조한다. 전체 등록 순서와 ID는 `verified.json`에서 확인한다. 이 검사는 빈 DB로 시작한 시연본에만 사용한다.
5. [통합 검증 안내](#로컬-통합-검증)에 따라 프론트엔드를 실행한다. 피드의 ID로 `/toons/{id}`를 열어 디지털 온누리상품권 기사와 나빌 라자브 기사를 확인한다. 표지 → 네 컷 → 마무리에서 말풍선, 저자·기관, 원문과 이용 조건 링크, 번역·재구성 표시를 점검한다. 기존 2편 통계 시연은 전용 국내외 한 쌍을 유지한다.

### 이번 시연의 제작 범위

- 국내 기사는 본문과 기관명, 수정 차수, 공공누리 제1유형 표기를 갖춘 보관본을 사용했다. 해외는 원저자와 CC BY 3.0 근거를 확인한 한 편을 선택했다. 근거를 확보하지 못한 해외 후보는 보류했다. 날짜와 계획은 기사 발행 시점을 기준으로 읽는다.
- 이번 시연에는 내장 이미지 도구로 만든 무자막 원화를 채택했다. 원화 메타데이터는 `gpt-image`이며 구체적인 버전은 확인되지 않았다. 2×2 원화를 분할하고 화면 비율과 여백을 조정한 뒤 sRGB JPEG 1080×1920으로 확대 저장했다. 서비스의 GMS 모델 설정은 그대로 유지한다.
- 실배치용 후보 한 건은 공개 시드 밖에 보관한다. 시연 직전에 실제 수집 결과와 기존 기사의 공급원·원문 키·수정 차수를 다시 대조한다. 시드 검증 중에는 유료 GMS 요청을 보내지 않는다.

## 시연 자료 준비

```text
backend/seed/
  policy/<key>/
    article.json
    storyboard.json
    01.jpg
    02.jpg
    03.jpg
    04.jpg
  global-voices/<key>/
    (동일한 여섯 파일)
```

- 한 공급원만 있어도 된다. 폴더명 `<key>`는 결과 보고에 사용할 짧은 별칭이다. 실제 중복 판정은 공급원과 기사 키로 한다. 심볼릭 링크는 입력 경로로 사용하지 않는다.
- `article.json`은 UTF-8, 최대 4 MiB다. 최상위에 `category`, `article`을 두고 해외 원문인 경우 `rightsHtml`도 넣는다. `article`은 [Article](../backend/src/main/java/io/newstoon/persistence/Article.java)의 필드 전부를 쓴다. 발행일은 `YYYY-MM-DD` 문자열이다. 저자나 수정 차수가 없는 경우에도 해당 필드에 `null`을 명시한다.
- `storyboard.json`은 UTF-8, 최대 1 MiB다. [대본 규격 v1](comic-generation/contract.schema.json) 전체 문서에 원문, 등장인물, 화풍, 네 컷과 이미지 규격을 포함한다. `request.article`의 기사 ID, 수정 차수, 제목, 발행처, 저자, URL, 발행일, 언어와 라이선스가 원문과 일치해야 한다.
- 근거는 [대본 생성기와 같은 규칙](../backend/src/main/java/io/newstoon/storyboard/StoryboardPresets.java)으로 만든다. 빈 줄을 제외한 두 문단 이상이면 줄별로, 한 줄이면 언어별 문장 단위로 나눠 순서대로 `F1`, `F2` 등을 붙인다. 번역 전 원문과 일치하는 본문을 사용한다. 근거 ID와 수치 검사는 문맥과 번역의 의미까지 보장하지 않으므로 게시 전 직접 대조한다.
- 본편은 [이미지 저장 규격](news-toon-batch.md#본편-이미지-생성과-조회)을 적용한다. 불투명 sRGB JPEG 1080×1920, 한 장당 1,572,864바이트 이하다. 모델 호출과 재인코딩은 없다. 표지와 참고문헌은 Vue가 구성한다.

| 필드 | 정책브리핑 | Global Voices |
| --- | --- | --- |
| `category` | `POLICY`, `ECONOMY`, `IT`, `SOCIETY` | `GLOBAL` |
| `sourceProvider`, `sourceLang` | `POLICY_BRIEFING`, `KO` | `GLOBAL_VOICES`, `EN` |
| `sourceArticleKey` → 대본 `articleId` | `NewsItemId` 문자열 | RSS GUID, 없으면 원문 링크 |
| `sourceRevision` | 실제 `ModifyId` 양의 정수 문자열 | `null` |
| `publisher`, `author` | 발행기관, 원저자 또는 `null` | `Global Voices`, 원저자 필수 |
| `licenseCode`, `licenseUrl` | `KOGL_1`, `https://www.kogl.or.kr/info/licenseType1.do` | `CC_BY`, `https://creativecommons.org/licenses/by/3.0/` |

해외 기사는 개별 기사 페이지의 저장본을 `rightsHtml` 문자열에 넣는다. HTML을 JSON 직렬화할 때 따옴표와 줄바꿈을 이스케이프한다. [수집 단계의 검사](../backend/src/main/java/io/newstoon/collection/GlobalVoicesRights.java)와 같은 방식으로 canonical URL, 제목, 미디어를 제외한 본문, 작성자와 기사별 라이선스를 대조한다. 전재 문구, 상충하는 조건, 크레딧 누락은 거절한다. 서버가 최신 페이지를 조회하지 않으므로 제작자가 실제 원문에서 확인한 자료만 사용한다. HTML은 DB에 저장하지 않는다.

## 실제 등록과 재등록

H2 파일을 열고 있는 서버를 먼저 종료한다. `backend/`에서 다음 명령을 실행한다.

```powershell
.\mvnw.cmd package
java -jar target/newstoon-api-0.1.0-SNAPSHOT.jar --import-seed=./seed
```

- `local` 프로필에서만 등록한다. 서버와 명령이 같은 `NEWSTOON_DB_PATH` 및 `NEWSTOON_UPLOAD_ROOT`를 사용해야 한다. 기본값은 각각 `./data/newstoon`, `./uploads`다. 실제 자료 폴더와 인증 정보는 커밋하지 않는다.
- `IMPORTED`와 `CORRECTED`에는 뉴스툰 ID를 표시한다. `SKIPPED`에는 같은 기사(`DUPLICATE`)와 이전 차수(`OUTDATED_REVISION`)를 구분한다. 같은 차수로 그림만 바꿔도 기존 공개본을 교체하지 않는다.
- `FAILED`는 기사 폴더, 사유와 해당 파일 또는 컷 번호를 표시한다. 오류가 있는 기사만 보류하고 나머지는 처리한다. 입력이 비거나 실패가 한 건이라도 있으면 종료 코드 1, 성공 및 건너뜀만 있으면 0이다. 원본을 고친 뒤 같은 명령을 실행한다.
- 더 높은 정책기사 차수는 기존 기사와 뉴스툰 ID, 조회수를 유지한다. [공통 게시 처리](../backend/src/main/java/io/newstoon/persistence/NewsToonPublisher.java)가 기사, 대본, 네 컷을 한 트랜잭션에서 교체한다. 도중에 다른 정정본이 앞서거나 DB 저장에 실패하면 새 이미지 폴더만 정리한다. 성공한 정정의 이전 폴더는 보존하고 DB가 참조하는 새 URL만 공개한다.
- 기존 H2에는 `newstoon.generation_source`와 `storyboard_json` 열만 추가하고 과거 행의 출처는 추정하지 않는다. #9에서도 같은 게시 처리를 사용한다. [Spring Boot 조회 안내](api/README.md)에 따라 같은 DB와 업로드 폴더로 서버를 실행하면 등록한 자료를 목록과 상세에서 확인할 수 있다. [통합 테스트](../backend/src/test/java/io/newstoon/seed/SeedImporterTest.java)는 저장소에서 다시 읽은 기사·뉴스툰·컷으로 [상세 응답 규격](api/feed.schema.json)을 검사한다.

## 시연 기사 20편과 RAG 근거 동시 복원

시연 묶음의 `seed/evidence.json`에는 정책브리핑 19편과 Global Voices 1편의 [근거 자료](api/rag/demo-evidence.json)가 들어간다. 기사별로 원문 요약 한 건과 추가 자료 한 건을 연결했다. 두 편만 사용하는 [개별 등록 예제](api/rag/evidence.json)는 그대로 유지한다.

기존 #61 묶음에는 근거 파일이 없다. `backend/`에서 시연용 `seed/`를 준비하고 아래처럼 근거 파일을 한 번 추가한다. 새 묶음에 이미 있다면 복사는 건너뛴다. 다른 기사 모음에는 이 파일을 넣지 않는다.

```powershell
if (!(Test-Path ./seed/evidence.json)) {
    Copy-Item ../docs/api/rag/demo-evidence.json ./seed/evidence.json
}
$env:NEWSTOON_DB_PATH = "./data/demo63/news"
$env:NEWSTOON_UPLOAD_ROOT = "./uploads/demo63"
$env:NEWSTOON_GMS_ENABLED = "false"
$jar = "target/newstoon-api-0.1.0-SNAPSHOT.jar"
java -jar $jar --import-seed=./seed
java -jar $jar --import-seed=./seed
java -jar $jar --server.address=127.0.0.1
```

빈 DB에서는 기사 20편과 근거 문서 40건이 등록되고, 재실행하면 기사 20편을 건너뛰고 문서 40건은 변경 없이 유지된다. 서버 기동 후 별도 터미널의 `backend/`에서 `node ../docs/api/rag/verify-demo.mjs`를 실행한다. 기본 포트는 8000이고 다른 포트는 인수로 지정한다. [검증 스크립트](api/rag/verify-demo.mjs)는 시연 전용 DB에서 61개 문단의 검색 결과를 출처·문단 위치·답변의 인용 번호와 대조한다. 국내외 질문 10개 중 6개는 정해진 문단을 인용하고, 다른 기사에만 답이 있거나 자료가 부족한 4개는 인용을 반환하지 않아야 한다. 근거에 없는 평균 나이와 [기존 예제 10문항](api/rag/questions.json)도 따로 확인한다.

- 근거 파일을 생략하면 기존 기사 등록만 수행한다. 파일이 있으면 등록에 실패한 기사가 없을 때만 근거를 처리한다. 건너뛴 기사도 대상이므로 이전 시연 DB에 근거만 보충할 수 있다.
- 공급자·기사 키·수정 차수가 시드와 일치해야 한다. 누락·중복·다른 기사 또는 저장 오류가 있으면 근거 묶음 전체를 취소한다. 앞서 등록된 기사와 이미지는 남아 있으므로 파일을 고치고 다시 실행한다.
- 문서마다 발행처, 출처 링크, 이용 조건과 확인일을 기록했다. 문단 위치는 해당 페이지의 소제목, 문구 또는 수집 본문 순서로 찾는다. 정책브리핑과 Global Voices는 기사 본문을 한국어로 요약했다. 유럽연합 집행위원회 FAQ는 [재사용 안내](https://commission.europa.eu/legal-notice_en)를 참고했고 [걸프 인권센터 소개](https://www.gc4hr.org/our-purpose/)는 확인한 사실만 정리했다. 원문 전체와 이미지는 저장소에 추가하지 않는다.

## 로컬 통합 검증

Spring Boot와 Vue를 연결해 같은 피드를 관리자와 독자 입장에서 확인한다. 필요한 환경은 JDK 21, Node.js 24, pnpm 11과 PowerShell이다. 아래 절차는 외부 수집 키와 GMS 없이 실행할 수 있다.

### 1. 공개본 보존 검사

`backend/`에서 실행한다. 전체 `.\mvnw.cmd -B -ntp verify`와 GitLab CI에도 포함된다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=FeedApiTest#duplicateSeedAndMockJobsPreserveBothPublicToons" test
```

[통합 테스트](../backend/src/test/java/io/newstoon/seed/FeedApiTest.java)는 임시 H2와 업로드 폴더를 사용한다. 국내외 시드 재등록 직후, 이미지 저장 실패 직후, 두 공급원 각각의 MOCK 성공 직후에 HTTP로 목록과 상세 JSON, JPEG 8장의 바이트를 처음과 비교한다. 테스트가 임시 경로에 파일을 만들어 폴더 생성을 막으므로 로그에 `images STORAGE_FAILED`가 한 번 나타난다. 최종 테스트 실패와 오류는 모두 0이어야 한다. 실제 업로드 폴더를 변경해 실패를 유도하지 않는다.

### 2. 화면용 데이터 준비

1. `backend/`에서 아래 명령으로 두 기사에 맞는 [RAG 예시](api/rag/README.md#근거-등록과-색인)를 생성한다. 본문과 해외 크레딧은 합성 자료이며 그림은 도형 JPEG다.
2. `RAG_SEED=` 뒤의 새 경로를 아래 `$seed`에 넣는다. 실행 중인 다른 서버와 DB를 공유하지 않는다. 같은 PowerShell 창에서 `$root`와 `$paths`를 유지한다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=EvidenceStoreTest#importTwice" "-Dnewstoon.rag.example=true" package
```

```powershell
$seed = 'target/rag-seed-여기에번호'
$jar = 'target/newstoon-api-0.1.0-SNAPSHOT.jar'
$root = 'target/check-' + [guid]::NewGuid().ToString('N')
$paths = @("--NEWSTOON_DB_PATH=./$root/db/newstoon", "--NEWSTOON_UPLOAD_ROOT=$root/uploads",
           '--NEWSTOON_GMS_ENABLED=false', '--NEWSTOON_VARIANT_LOCAL_PORT=0')
$root
foreach ($inputPath in @("--import-seed=$seed", "--import-seed=$seed", "--import-evidence=../docs/api/rag/evidence.json")) {
    java -jar $jar $inputPath @paths
    if ($LASTEXITCODE) { throw "등록 실패 $inputPath" }
}
java -jar $jar @paths
```

첫 등록은 신규 2건, 두 번째는 `DUPLICATE` 2건이고 근거 자료는 4건이다. [관리자 준비 절차](api/auth.md#로컬에서-확인하기)에 따라 임시 계정 한 명만 관리자로 전환한다. 서버를 중지한 상태에서 방금 만든 `$root/db/newstoon`에 연결하고, 다시 시작할 때도 `java -jar $jar @paths`를 쓴다. 다른 터미널에서 `frontend/`로 이동해 `pnpm install --frozen-lockfile`, `pnpm build`, `pnpm dev`를 실행한다. `dev:feed`와 `demo:batch`는 모의 서버이므로 이번 검증에는 사용하지 않는다.

**실제 기사로 반복할 때**는 [등록 규격](seed-import.md)에 맞춰 저장소 밖에 보관한 시드 경로를 지정하고 새 `$root`에서 시작한다. 국내는 정책브리핑 기사 `148977599` 차수 `14`, 해외는 Global Voices GUID `https://globalvoices.org/?p=861534`를 쓰면 [기존 근거](api/rag/README.md)를 연결할 수 있다. 실제 본문으로 대본의 근거 문단과 컷별 번호를 다시 맞춘다. 해외는 개별 원문 HTML로 작성자·본문·이용 조건까지 검증한다. 다른 기사는 해당 기사에 맞는 근거 파일을 준비한다. 원문 덤프, DB, 업로드 자료와 인증값은 커밋하지 않는다.

### 3. 관리자 실행부터 피드 재조회까지

| 순서 | 조작 | 통과 기준 |
| --- | --- | --- |
| 1 | [관리자 배치](http://127.0.0.1:3000/admin/batch)에서 정책브리핑과 Global Voices를 각각 MOCK으로 실행하고 두 ID를 적는다. | 각 실행이 모의 완료, 이미지 4/4, 전송 0회로 끝난다. |
| 2 | 공지를 게시하고 상단에 고정한다. 새 탭의 [홈](http://127.0.0.1:3000)에서 독자로 가입한다. | 홈 공지가 보이고 관리자 회원 검색에 해당 독자가 나온다. |
| 3 | 좋아요, 저장함, 댓글 작성·삭제를 확인한다. 테스트 독자를 정지하고 다시 해제한다. | 정지 시 다음 인증 요청과 새 로그인이 거절된다. 해제 후 새로 로그인하면 저장함이 복구된다. |
| 4 | 국내에서 EU 코드 위치를 묻고 해외 기사에서 같은 질문을 반복한다. 해외에서 센터가 보고서를 내는 두 언어를 묻는다. | 국내에서 EU 집행위원회를 인용한다. 해외에서는 첫 질문에 근거 부족, 두 번째에 영어·아랍어와 걸프 인권센터 출처가 나온다. |
| 5 | 관리자 실행 이력에서 앞의 ID 둘을 다시 열고 홈을 새로고침한다. | 공급원과 결과가 유지되고 새 공개본 링크는 없다. 피드에는 처음과 같은 두 건만 남는다. |
| 6 | 두 기사에서 4컷 판을 열고 3컷을 고른다. [사전 제작 변형](api/variants.md)이 있으면 인물과 화풍을 선택한다. | 3컷으로 복귀한다. 준비된 버전만 네 장 모두 전환되며 기사 출처가 유지된다. |
| 7 | [목록](http://127.0.0.1:8000/api/toons)의 각 ID로 프론트의 `/toons/{id}`를 연다. | 표지 → 본편 1~4컷 → 마무리와 출처가 순서대로 보인다. 원제, 발행처 또는 저자, 날짜, 원문과 이용 조건 링크, 재구성 표시를 대조한다. |

### 4. 실패와 복원

- 두 서버를 종료하고 같은 시점의 `db/`와 `uploads/`를 한 쌍으로 백업한다. 복원은 새 폴더에 두 디렉터리를 함께 복사하고 `$root`를 복사 위치로 설정한 뒤 `$paths`를 다시 만들어 시작한다. 실행 ID와 피드, 이미지 8장을 확인하고 재로그인한다. `target/`은 Maven clean으로 지워지므로 보존할 자료는 밖에 둔다.
- 백업 없이 시드만 있다면 새 DB에 시드, 근거, 준비된 변형 순서로 다시 등록한다. 회원·반응·배치 이력은 시드로 복구되지 않는다. 이미지 오류가 나면 DB와 업로드 경로, 파일 존재 여부, 쓰기 권한을 점검한다.
- 실제 GMS는 키와 예산을 별도로 승인받았을 때만 [실행 절차](api/admin-console.md#배치-실행-요청)를 따른다. 미등록 기사 최대 한 건으로 실행 ID, 새 공개본 ID와 네 컷 노출을 추적한다. 미실행·후보 없음·차단·실패와 MOCK 완료는 실호출 성공에서 제외한다.
- [사용량](ai-usage.md)이 `UNKNOWN`이면 비용 미확인으로 기록한다. `PENDING`이나 `REQUEST_FAILED`가 남으면 실행 ID와 실패 단계를 보존하고 공급자 미수신을 확인하기 전에는 재전송하지 않는다.
