# 사전 제작 뉴스툰 로컬 등록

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
5. [통합 검증 안내](local-integration.md)에 따라 프론트엔드를 실행한다. 피드의 ID로 `/toons/{id}`를 열어 디지털 온누리상품권 기사와 나빌 라자브 기사를 확인한다. 표지 → 네 컷 → 마무리에서 말풍선, 저자·기관, 원문과 이용 조건 링크, 번역·재구성 표시를 점검한다. 기존 2편 통계 시연은 전용 국내외 한 쌍을 유지한다.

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
- 본편은 [이미지 저장 규격](panel-images.md)을 적용한다. 불투명 sRGB JPEG 1080×1920, 한 장당 1,572,864바이트 이하다. 모델 호출과 재인코딩은 없다. 표지와 참고문헌은 Vue가 구성한다.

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

빈 DB에서는 기사 20편과 근거 문서 40건이 등록되고, 재실행하면 기사 20편을 건너뛰고 문서 40건은 변경 없이 유지된다. 서버 기동 후 별도 터미널의 `backend/`에서 `node ../docs/api/rag/verify-demo.mjs`를 실행한다. 기본 포트는 8080이고 다른 포트는 인수로 지정한다. [검증 스크립트](api/rag/verify-demo.mjs)는 시연 전용 DB에서 61개 문단의 검색 결과를 출처·문단 위치·답변의 인용 번호와 대조한다. 국내외 질문 10개 중 6개는 정해진 문단을 인용하고, 다른 기사에만 답이 있거나 자료가 부족한 4개는 인용을 반환하지 않아야 한다. 근거에 없는 평균 나이와 [기존 예제 10문항](api/rag/questions.json)도 따로 확인한다.

- 근거 파일을 생략하면 기존 기사 등록만 수행한다. 파일이 있으면 등록에 실패한 기사가 없을 때만 근거를 처리한다. 건너뛴 기사도 대상이므로 이전 시연 DB에 근거만 보충할 수 있다.
- 공급자·기사 키·수정 차수가 시드와 일치해야 한다. 누락·중복·다른 기사 또는 저장 오류가 있으면 근거 묶음 전체를 취소한다. 앞서 등록된 기사와 이미지는 남아 있으므로 파일을 고치고 다시 실행한다.
- 문서마다 발행처, 출처 링크, 이용 조건과 확인일을 기록했다. 문단 위치는 해당 페이지의 소제목, 문구 또는 수집 본문 순서로 찾는다. 정책브리핑과 Global Voices는 기사 본문을 한국어로 요약했다. 유럽연합 집행위원회 FAQ는 [재사용 안내](https://commission.europa.eu/legal-notice_en)를 참고했고 [걸프 인권센터 소개](https://www.gc4hr.org/our-purpose/)는 확인한 사실만 정리했다. 원문 전체와 이미지는 저장소에 추가하지 않는다.
