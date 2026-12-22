# 기사별 질문과 근거 검색

[검증 질문](#기사별-근거-검색) · [근거 복원](#근거-등록과-색인) · [문답 API](#기사별-질문-api)

[피드 상세 예시](../README.md)에 있는 두 기사를 대상으로 삼았다. 기사만으로 답할 수 있는 질문과 배경 자료를 읽어야 답할 수 있는 질문을 구분하고, 다른 기사에서 답을 가져오는 오류를 확인한다.

- [evidence.json](evidence.json)에는 원문 2건과 추가 자료 2건에서 정리한 한국어 근거 문단 6개가 있다. 각 문단의 `locator`는 원문에서 대조할 위치다.
- [questions.json](questions.json)에는 기사별 5문항, 기대 답변과 근거 문단 ID가 있다. 정답 유출을 막기 위해 이 파일은 색인과 답변 생성 입력에서 제외한다.

## 국내 · [라디오에도 여권이 생긴다면?](../examples/policy-briefing.json)

[기후에너지환경부의 정책브리핑 기사](https://www.korea.kr/news/policyNewsView.do?newsId=148977599)에는 한국형 디지털제품여권으로 제공할 정보가 나온다. 소비자가 여권을 어떻게 여는지는 설명하지 않는다. 비교 사례로 [유럽연합 집행위원회의 디지털제품여권 FAQ](https://single-market-economy.ec.europa.eu/single-market/digital-product-passport/explore-our-faqs_en) 중 소비자 대상 14·15번을 연결했다.

| 확인할 질문 | 기대 답변의 핵심 | 근거 문단 |
| --- | --- | --- |
| 수리 업체에는 어떤 정보를 제공할 계획인가? | 핵심 부품의 위치와 해체 방법 | `k-dpp-audience` |
| EU에서는 어디에 있는 코드를 스캔하나? | 제품·포장·동봉 문서에 있는 코드. QR 코드는 한 예다. | `eu-dpp-scan` |
| 한국의 소비자용 정보와 EU에서 스마트폰 없이 확인하는 방법은? | 한국은 수명·환경성 정보를 제공할 계획이다. EU 안내에는 노트북과 일부 매장 키오스크가 나온다. | `k-dpp-audience`, `eu-dpp-devices` |
| 국내 모든 라디오에 QR 코드를 붙여야 하는 날짜는? | 의무 대상과 날짜를 확인할 수 없다. 계획 기간이나 EU의 예시로 시행일을 추정하지 않는다. | 없음 |

## 해외 · [나빌 라자브가 지키려 했던 사람들](../examples/global-voices.json)

[Khalid Ibrahim의 Global Voices 기사](https://globalvoices.org/2026/12/08/bahrains-nabeel-rajab-milestones-in-a-remarkable-human-rights-career-and-a-transnational-legacy/)는 나빌 라자브가 걸프 인권센터(GCHR)를 설립하는 과정에서 맡은 역할을 설명한다. 센터의 발간 언어와 구체적인 지원 방식은 [센터의 활동 소개](https://www.gc4hr.org/our-purpose/) 중 ‘Connecting the Gulf Region to international communities’에서 보완했다.

| 확인할 질문 | 기대 답변의 핵심 | 근거 문단 |
| --- | --- | --- |
| 라자브가 센터 설립을 주도한 해와 당시 직책은? | 2011년, 초대 사무국장 | `rajab-role` |
| 센터가 보고서와 호소문을 내는 두 언어는? | 영어와 아랍어 | `gchr-outreach` |
| 라자브의 직책과 센터의 활동가 지원 방식은? | 초대 사무국장. 센터가 긴급 지원과 역량 강화 교육을 제공한다. | `rajab-role`, `gchr-support` |
| 2011년 라자브가 직접 교육한 인원은? | 직접 교육했다는 사실과 인원을 확인할 수 없다. 기관의 활동을 개인의 실적으로 돌리지 않는다. | 없음 |

## 같은 질문으로 기사 범위 확인하기

각 기사의 다섯 번째 문항은 상대 기사의 추가 자료 질문과 문구가 같다. 질문을 유지한 채 뉴스툰만 전환해 답변과 인용이 함께 달라지는지 확인한다.

| 질문 | 국내 102 | 해외 101 |
| --- | --- | --- |
| EU 디지털제품여권을 여는 방법 | `policy-scan` · EU FAQ 인용 | `global-scope` · 근거 부족 |
| 걸프 인권센터의 발간 언어 | `policy-scope` · 근거 부족 | `global-languages` · 센터 소개 인용 |

1. 현재 기사에 연결된 문단만 검색한다. `ARTICLE`은 원문, `SUPPLEMENT`는 추가 자료, `COMBINED`는 두 문서가 필요하다. `evidenceIds`의 각 문단이 속한 문서의 제목·제공처·링크를 대조한다.
2. `INSUFFICIENT`에는 답을 뒷받침할 정보가 없고, `CROSS_ARTICLE`에는 다른 기사에만 답이 있다. 둘 다 `evidenceIds`가 비어 있다. 확인할 수 없는 내용을 밝히고 인용은 생략한다. 시스템 오류로 처리하지 않는다.
3. `expectedAnswer`와 의미를 비교한다. 표현이 달라도 주체, 시점, 계획 여부, 인용이 정확해야 한다. 사전 작성한 답변을 시연 화면에서 그대로 보여줄 경우 **예시 답변**으로 표시한다.

## 기사 연결과 갱신

| 피드 예시 번호 | 공급원 | 수집 키 | 수정 차수 |
| --- | --- | --- | --- |
| `102` | `POLICY_BRIEFING` | `148977599` | `14` |
| `101` | `GLOBAL_VOICES` | `https://globalvoices.org/?p=861534` | `null` |

- `exampleToonId`는 #2의 모의 응답과 질문을 연결한다. 실제 DB의 `article_id`나 `toon_id`는 등록 시 정해진다. [등록 규칙](../../seed-import.md)에 따라 `sourceProvider`와 `sourceArticleKey`로 기사를 찾고 `sourceRevision`을 대조한다. 정책브리핑은 수집한 NewsItemId와 ModifyId, Global Voices는 RSS GUID를 썼다. 해외 기사의 인용 링크는 GUID와 별개로 원문 주소를 사용한다.
- `updatedOn`은 이 저장소에서 근거를 검토·갱신한 날짜다. 출처에 발행일이 없는 경우 `publishedDate`는 `null`이다. 원문이 정정되거나 추가 자료가 바뀌면 해당 문단, 질문, 인용, 갱신일을 함께 재검토한다.
- 원문 출처와 이용 조건은 각 기사 문서의 `license`와 피드 상세에 있다. 영문 자료는 한국어로 요약했다. 추가 자료에는 기사 라이선스를 적용하지 않는다. 사진과 원문 전문은 포함하지 않았다.

## 오프라인 검증

`backend/`에서 다음 명령을 실행한다. 기존 Maven 테스트 리소스 경로를 사용하므로 DB, 수집 API, GMS 키가 필요 없다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=RagEvidenceTest,FeedContractTest" test
```

[검증 코드](../../../backend/src/test/java/io/newstoon/RagEvidenceTest.java)는 피드 출처·수집 키, 문서와 문단의 고유성, 질문 길이, 기사별 인용 범위와 교차 질문 쌍을 확인한다. 원문 대조와 기대 답변의 의미 평가는 위 표를 기준으로 사람이 확인한다. [기사별 자료 등록과 문단 색인](#근거-등록과-색인)은 #24와 #25에서 지원한다. 로컬 색인은 질문과 기대 답변을 읽지 않는다. [기사별 질문 API](#기사별-질문-api)는 검색한 문단을 인용해 로컬에서 답변을 구성한다. 검증용 기대 답변은 서버에 포함하지 않는다.

## 기사별 근거 검색

[ArticleRetrieval.search(toonId, question)](../../../backend/src/main/java/io/newstoon/rag/ArticleRetrieval.java)는 현재 보고 있는 뉴스툰의 실제 DB 번호와 질문만 받는다. 예를 들어 “EU가 안내한 디지털제품여권은 어디에 있는 코드를 스캔해서 여나요? QR 코드도 쓸 수 있나요?”를 정책 기사에서 검색하면 `eu-dpp-scan` 문단과 유럽연합 집행위원회 FAQ 링크가 나온다. 같은 질문을 나빌 라자브 기사에서 검색하면 후보가 없다.

| 입력과 상태 | 내부 반환값 |
| --- | --- |
| 질문이 누락됐거나 공백뿐이거나 원래 입력이 300자를 초과함 | `IllegalArgumentException`. 유니코드 코드 포인트로 센다. |
| 미등록 또는 [공개 피드 기준](../README.md)을 충족하지 못한 뉴스툰 | `Optional.empty()` |
| 공개됐지만 자료가 없거나 관련 문단이 없음 | `Optional.of(List.of())` |
| 공개된 뉴스툰에 관련 문단이 있음 | 유사도순으로 최대 3개를 담은 목록을 `Optional`로 반환한다. |

- [공개 여부 확인](../../../backend/src/main/java/io/newstoon/feed/FeedService.java)과 검색을 같은 읽기 트랜잭션에서 처리한다. [조회 쿼리](../../../backend/src/main/java/io/newstoon/rag/PassageMapper.java)는 기사와 자료를 먼저 한정한다. 같은 문단 ID가 다른 기사에 있어도 그 자료에서 출처를 가져오지 않는다.
- 각 결과는 문서 ID와 버전, 문단 ID, 조각 번호, 인용 위치, 본문, 유사도와 `source`를 담는다. `source`에는 자료 키, 원문·추가 자료 구분, 제목, 제공처, 링크, 갱신일이 들어간다.
- 시연용 기본값은 최고 점수의 70% 이상이면서 코사인 유사도 0.10 이상이다. 앞뒤 공백을 제외하고 두 글자 이하인 검색어는 긴 문단에서 점수가 낮아질 수 있어 절대 하한을 적용하지 않는다. 유사도가 0인 문단은 항상 제외한다. 이 점수로 답변의 정확성이나 근거 충족 여부를 판단할 수는 없다.

`backend/`에서 아래 [통합 테스트](../../../backend/src/test/java/io/newstoon/seed/ArticleRetrievalTest.java)를 실행한다. 임시 H2와 합성 뉴스툰을 사용한다. 질문 6개의 문단과 출처, 교차 질문 2개의 빈 결과를 대조한다. 별도 사례에서는 두 기사에 동일한 자료 키와 문단 ID를 부여하고 문구가 더 비슷한 다른 기사로 넘어가지 않는지 확인한다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=ArticleRetrievalTest" test
```

## 근거 등록과 색인

[검증표](README.md)의 두 기사를 [사전 제작본](../../seed-import.md)이나 배치로 DB에 먼저 등록한다. 그다음 같은 DB에 [evidence.json](evidence.json)을 연결한다. `--import-evidence`는 자료 저장과 문단 색인을 함께 처리한다. 로컬에서만 실행하며 웹 서버를 띄우거나 외부 요청을 보내지 않는다. 질문과 기대 답변 파일은 등록과 색인에서 제외한다.

### 임시 DB에서 재현하기

JDK 21과 PowerShell을 사용한다. `backend/`에서 아래 명령을 실행하면 [테스트](../../../backend/src/test/java/io/newstoon/seed/EvidenceStoreTest.java)가 해당 기사 키에 맞춘 합성 본문과 도형 JPEG를 생성한다. 일반 `--import-seed` 안내의 온누리상품권 예시는 기사 키가 다르다. 합성 자료는 검증용으로만 사용한다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=EvidenceStoreTest#importTwice" "-Dnewstoon.rag.example=true" package
```

로그에서 `RAG_SEED=` 뒤의 경로를 복사해 아래 첫 줄에 넣는다. 빈 DB에서 시작하려면 방금 생성한 경로를 사용한다. 같은 파일 DB를 사용하는 서버는 먼저 종료한다.

```powershell
$seed = 'target/rag-seed-여기에번호'
$jar = 'target/newstoon-api-0.1.0-SNAPSHOT.jar'
$paths = @("--NEWSTOON_DB_PATH=./$seed-db/newstoon", "--NEWSTOON_UPLOAD_ROOT=$seed-uploads")
$evidence = '../docs/api/rag/evidence.json'
java -jar $jar "--import-seed=$seed" @paths
if ($LASTEXITCODE) { throw '기사 등록 실패' }
foreach ($run in 1, 2) {
    java -jar $jar "--import-evidence=$evidence" @paths
    if ($LASTEXITCODE) { throw "근거 등록 실패 ($run)" }
}
```

첫 등록에서 원문 2건과 추가 자료 2건을 저장해 문단 6개를 색인한다. 같은 파일을 다시 등록하면 자료는 변경 없음 4건으로 표시되고 색인도 6개로 유지된다. 다음 명령은 복사본에서 EU FAQ 제목과 갱신일만 바꾼다. 앞서 만든 임시 DB에서만 실행한다.

```powershell
$copy = Get-Content -Raw -Encoding UTF8 $evidence | ConvertFrom-Json
$doc = $copy.articles[0].documents[1]
$doc.title = '디지털제품여권 FAQ (갱신 테스트)'
$doc.updatedOn = '2026-12-19'
$updated = "$seed-updated.json"
[IO.File]::WriteAllText((Join-Path (Get-Location) $updated), ($copy | ConvertTo-Json -Depth 16))
java -jar $jar "--import-evidence=$updated" @paths
if ($LASTEXITCODE) { throw '자료 갱신 실패' }
```

갱신 1건, 변경 없음 3건이 나오고 `eu-dpp`만 버전 2가 된다. 임시 DB와 자료는 `target/` 아래에 있어 Maven `clean` 시 사라진다.

### 문단 검색과 재색인

- **기존 DB**에서 #24로 등록한 자료를 검색하려면 최신 자료 파일로 `--import-evidence`를 다시 실행한다. 테이블은 기동할 때 추가한다. 파일에 포함된 문서의 색인만 다시 만들며 내용이 같으면 문서 ID와 버전을 유지한다. 기존 파일을 수정했다면 갱신한 파일을 사용한다.
- **문단 분할**은 [PassageIndex](../../../backend/src/main/java/io/newstoon/rag/PassageIndex.java)가 담당한다. 각 `passages[]`를 줄바꿈으로 나누고 빈 줄을 건너뛴다. 긴 줄은 최대 512 유니코드 코드 포인트로 자르되 가능하면 후반부의 공백에서 끊는다. 원래 문단 ID와 인용 위치는 유지하고 조각 번호는 1부터 매긴다.
- **로컬 벡터**는 [LocalEmbedding](../../../backend/src/main/java/io/newstoon/rag/LocalEmbedding.java)의 `char-2-3-v1`을 쓴다. NFKC 정규화와 소문자 변환 후 각 단어에서 연속한 두세 글자 조합을 뽑는다. 한 글자 단어는 그대로 쓴다. 등장한 조합만 저장하는 이진 희소 벡터로, GMS 키나 모델 다운로드가 필요 없다.
- **조회**는 내부 메서드 `PassageIndex.search(toonId, question, limit)`로 실행한다. [조회 SQL](../../../backend/src/main/java/io/newstoon/rag/PassageMapper.java)은 현재 기사 차수, 문서 버전, 색인 방식이 일치하는 행만 읽는다. 겹치는 글자 조합이 있는 후보를 코사인 유사도 순으로 반환한다. 동일 점수는 자료 키, 문단 ID, 조각 번호 순이다. 예를 들어 정책 기사에서 “키오스크”로 검색하면 `eu-dpp-devices`가 나온다.
- **갱신**은 문서와 색인을 한 트랜잭션에서 교체한다. 문단을 삭제하면 기존 조각도 사라진다. 파일 처리가 실패하면 기존 문서와 색인을 모두 복원한다. 분할이나 벡터 규칙을 바꿀 때는 `ENCODER` 값을 올리고 재색인한다.

소규모 시연에 맞춰 해당 뉴스툰의 문단만 메모리에서 비교한다. 표현이 다른 동의어를 놓치거나 공통 단어만으로 관련 없는 후보가 나올 수 있다. 점수만으로 답변 가능 여부를 판단하지 않는다. 문답에서 사용할 후보와 출처는 [기사별 근거 검색](README.md#기사별-근거-검색)으로 조회한다. [질문 API](#기사별-질문-api)에서 검색된 문단과 질문을 대조하고 수치·날짜 등 필요한 근거가 없으면 인용을 생략한다.

다음 명령으로 준비된 문서 4건의 최초 색인, 반복 실행과 복구, 갱신 시 문단 삭제, 기사 정정, 모의 서버 요청 0회와 사용량 기록 0건을 확인한다. 근거가 있는 질문 6개는 테스트에서만 읽고, 예상 문단이 1개면 상위 1개, 2개면 상위 2개를 대조한다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=LocalEmbeddingTest,EvidenceStoreTest" test
```

### 저장과 갱신 규칙

| 입력 | 처리 |
| --- | --- |
| `sourceProvider`와 `sourceArticleKey` | 실제 `article_id`를 찾는다. 연결된 뉴스툰이 있어야 한다. `exampleToonId`는 무시한다. |
| `sourceRevision` | 정책브리핑은 등록된 수정 차수와 같은 문자열, Global Voices는 `null`이다. 기사 정정 후 재검토하지 않은 이전 차수 자료는 조회에서 빠진다. |
| `documents[].id` | 기사 안에서 유지하는 자료 키다. 같은 키로 제목·제공처·링크·문단 등을 바꾸면 DB의 `document_id`를 유지하고 버전이 1 증가한다. 동일한 입력은 문서를 변경하지 않고 색인만 다시 만든다. |
| `kind`, `url` | 원문은 `ARTICLE`, 추가 자료는 `SUPPLEMENT`다. 기사 안에서 원문 링크와 문단 ID가 겹치면 거절한다. 원문의 제목, 제공처, 저자, 발행일, 언어, 링크, 이용 조건을 등록된 기사와 대조한다. |
| `updatedOn` | 자료를 검토한 날짜다. 기존보다 이른 날짜는 거절한다. 같은 날짜라도 내용이 바뀌면 갱신한다. |
| `passages` | 문단 ID, 근거 위치와 본문을 순서대로 보존한다. 추가 자료만 보낼 수도 있다. 생략한 자료는 삭제되지 않는다. |

- [등록기](../../../backend/src/main/java/io/newstoon/rag/EvidenceImporter.java)는 버전 1의 JSON 파일 하나를 읽는다. 최대 4 MiB이며 한 기사는 한 묶음으로 작성한다. 기사 미등록, 차수 불일치, 중복이나 형식 오류가 발생하면 파일 전체를 롤백한다. 한 기사만 준비됐다면 복사본의 `articles`에 그 기사만 남긴다.
- [저장 서비스](../../../backend/src/main/java/io/newstoon/rag/EvidenceStore.java)의 `save(articleId, evidence)`가 기사별로 등록을 직렬화한다. 기존 로컬 DB에는 시작 시 [스키마](../../../backend/src/main/resources/db/schema-h2.sql)가 `article_document` 테이블을 추가한다.
- `findByToonId(toonId)`는 해당 뉴스툰의 현재 기사 차수에 연결된 자료를 반환한다. 연결 자료가 없으면 빈 목록이다. 내부 저장소 조회이므로 독자용 API에서는 공개 가능 여부를 별도로 확인해야 한다. 피드 응답은 바뀌지 않는다.

## 기사별 질문 API

`POST /api/toons/{toonId}/chat`은 현재 공개된 뉴스툰에 연결된 근거에서 답을 제공한다. 회원과 비회원 모두 사용할 수 있다. 질문은 저장하지 않고 조회수도 올리지 않는다. 기본값(`NEWSTOON_CHAT_ENABLED=false`)은 외부 모델 호출 없이 로컬 발췌(`answerType: "LOCAL"`)로 동작하며, `NEWSTOON_CHAT_ENABLED=true`와 `NEWSTOON_CHAT_*` 설정이 있을 때만 GMS LLM 답변(`answerType: "GMS"`)을 사용한다.

### 추천 질문 조회

`GET /api/toons/{toonId}/chat/suggestions`는 회원과 비회원 모두 사용할 수 있다. 피드에서 받은 문자열 ID로 조회한다. 백엔드는 성공 응답의 `X-NewsToon-Chat-Mode` 헤더에 현재 답변 방식(`LOCAL` 또는 `GMS`)을 표시한다. 팀 데이터 검증 도구는 `LOCAL`을 확인한 경우에만 질문을 전송한다. 아래는 국내 기사 응답 예시다.

```json
{
  "toonId": "13",
  "questions": [
    "수리·재활용 업체에 어떤 정보를 제공할 계획인가요?",
    "소비자는 어디에 표시된 코드를 스캔하면 되나요?",
    "스마트폰이 없어도 디지털제품여권을 열 수 있나요?"
  ]
}
```

- [검수한 질문 목록](../../../backend/src/main/resources/chat-suggestions.json)은 공급자, 기사 키와 수정 차수로 구분한다. 각 질문의 `passageId`와 핵심 구절 `anchor`가 현재 검색 색인의 같은 문단에 있어야 노출한다. 시연용 20편은 각 3개다. #63의 근거를 복원했다면 DB를 바꾸거나 다시 등록할 필요가 없다.
- 추천을 조회할 때는 답변을 생성하지 않는다. 버튼을 누르면 해당 문장만 아래 질문 API로 보낸다. 답변 아래에 인용 번호, 출처 링크와 문단 위치가 표시된다.
- 근거가 없거나 검수한 질문이 없으면 200과 빈 `questions` 배열을 반환한다. 잘못된 ID는 400, 미등록·비공개 뉴스툰은 404다. 화면에서는 빈 목록과 요청 오류를 구별하고 오류 시 다시 시도할 수 있다. 어느 경우에도 직접 입력할 수 있다.
- 새 기사를 추가할 때는 질문과 핵심 구절을 함께 검수한다. 시연 전용 DB로 서버를 켠 뒤 저장소 루트에서 `node docs/api/rag/verify-demo.mjs`를 실행해 모든 질문의 답변과 인용 위치를 확인한다.

### 질문 전송

`Content-Type: application/json`으로 문자열 필드 `question` 하나만 보낸다. 입력 길이는 앞뒤 공백을 포함해 유니코드 코드 포인트 기준 1~300자다. 공백뿐인 입력, 중복 필드, 추가 필드, 숫자와 배열은 거절한다. 경로에는 [피드](../README.md)에서 받은 문자열 ID를 쓴다. 예시 번호를 고정하거나 숫자로 변환하지 않는다.

```json
{"question":"키오스크"}
```

### 성공 응답

아래 예시는 정책브리핑 디지털제품여권 뉴스툰이 `1`로 등록된 경우다. 인용은 `[1]`부터 시작하며 각 번호가 `citations[].number`에 대응한다. 원문은 `ARTICLE`, 추가 자료는 `SUPPLEMENT`다. 링크는 해당 문서의 원문 주소이고 `updatedOn`은 근거 갱신일이다.

```json
{
  "toonId": "1",
  "status": "ANSWERED",
  "answerType": "LOCAL",
  "answer": "EU의 디지털제품여권 안내에 따르면 스마트폰이 없어도 온라인 쇼핑 중 노트북으로 여권을 열 수 있다. 일부 매장에서는 전용 기기나 키오스크로 확인할 수도 있다. [1]",
  "citations": [
    {
      "number": 1,
      "passageId": "eu-dpp-devices",
      "partNo": 1,
      "locator": "Consumers · 15. What if a consumer does not own a smartphone?",
      "kind": "SUPPLEMENT",
      "title": "Frequently Asked Questions on the Digital Product Passport (DPP)",
      "publisher": "European Commission",
      "url": "https://single-market-economy.ec.europa.eu/single-market/digital-product-passport/explore-our-faqs_en",
      "updatedOn": "2026-12-18"
    }
  ]
}
```

같은 질문을 근거가 없는 다른 기사에서 하면 HTTP 200과 함께 다음과 같이 응답한다.

```json
{
  "toonId": "2",
  "status": "INSUFFICIENT_EVIDENCE",
  "answerType": "LOCAL",
  "answer": "현재 기사와 연결된 자료만으로는 질문에 답하기 어렵습니다.",
  "citations": []
}
```

[검색](README.md#기사별-근거-검색) 결과가 비거나 [로컬 답변기](../../../backend/src/main/java/io/newstoon/rag/LocalAnswer.java)가 근거 부족으로 판단하면 출처를 표시하지 않는다. 질문의 글자 조합 중 30% 이상이 근거에 있어야 한다. 인원, 비용, 날짜, 시기나 특정 연도를 물으면 관련 수치와 표현이 있는지도 확인한다. 이 규칙은 질문의 의미를 완전히 판별할 수 없다. 동의어를 놓치거나 질문과 무관한 수치를 구별하지 못할 수 있다.

#### GMS LLM 답변 활성화 (선택)

자연어 질문 의도 파악이나 기사에 직접 없는 배경 개념 설명이 필요할 때는 개인용 `backend/config/application-secrets.yml`에 공통 키를 채우고 `NEWSTOON_CHAT_ENABLED`를 켠 뒤 서버를 재시작한다. [설정 양식](../../../backend/config/application-secrets.example.yml)을 사용하거나 아래 설정을 환경변수로 주입할 수 있다.

```yaml
NEWSTOON_CHAT_ENABLED: true
NEWSTOON_CHAT_PROVIDER: OPENAI_COMPATIBLE
NEWSTOON_CHAT_BASE_URL: https://gms.ssafy.io/gmsapi/api.openai.com/v1
NEWSTOON_CHAT_MODEL: gpt-4o-mini
NEWSTOON_CHAT_OUTPUT_PARAMETER: MAX_TOKENS
NEWSTOON_CHAT_API_KEY: "${NEWSTOON_GMS_API_KEY:}"
```

- 서버는 현재 공개 기사의 본문·요약과 연결된 근거 문단(유사도 높은 문단 우선, 최대 6개)을 질문과 함께 GMS `/chat/completions`에 전달한다.
- 응답의 `answerType`은 `"GMS"`다. 답변에서 실제 인용한 `[번호]`만 `1`부터 순차 재부여해 `citations`와 일치시킨다.
- 기사 근거 밖의 일반 배경 개념을 설명한 경우에는 `status: "ANSWERED"`, `citations: []`로 반환하며 화면에 **AI 배경 설명**으로 표시한다.
- 공급자 오류나 빈 응답은 내부 정보를 숨기고 `502 AI_UNAVAILABLE`로 반환한다.

### 오류 응답

오류 본문은 `{"code":"INVALID_PARAMETER","message":"question에 공백이 아닌 1~300자의 질문을 입력하세요.","field":"question"}` 형식이다. 필드와 무관한 오류에는 `field`가 `null`이다.

| HTTP | code | 처리 |
| --- | --- | --- |
| 400 | `INVALID_PARAMETER` | `toonId` 또는 `question`을 수정한다. |
| 401 | `INVALID_TOKEN` 등 | 선택적으로 보낸 인증 토큰이 유효한지 확인한다. |
| 404 | `TOON_NOT_FOUND` | 비공개 또는 미등록 작품이다. 피드를 갱신한다. |
| 502 | `AI_UNAVAILABLE` | AI 응답기 실패를 표시한다. 현재 로컬 구성에서는 테스트 대역으로만 재현한다. |
| 500 | `INTERNAL_ERROR` | 조회 등 서버 처리에 실패했다. 잠시 후 다시 시도한다. |

### 화면 연동

- [질문 패널](../../../frontend/src/components/ArticleChat.vue)은 릴스와 공개본 상세에서 같은 [질문 처리 코드](../../../frontend/src/readerChat.js)를 사용한다. Express가 질문 하나만 Spring Boot에 전달한다. 기사 본문, 이전 대화, 인증 정보, 스타일이나 모델 설정은 보내지 않는다.
- `answerType: LOCAL`은 화면에서 ‘로컬 발췌’, `answerType: GMS`는 출처가 있으면 ‘AI 답변’, 배경 설명으로 출처가 없으면 ‘AI 배경 설명’으로 표시한다. 미리 저장한 예시 답변은 사용하지 않는다. `answer`를 일반 텍스트로 렌더링하고 출처 링크는 `citations`에서만 만든다.
- 요청을 시작할 때의 ID와 현재 뉴스툰 ID를 대조하고, 작품이 바뀌면 이전 요청의 성공·오류를 현재 대화에 추가하지 않는다. `INSUFFICIENT_EVIDENCE`는 정상 결과로 처리한다.

- 완료한 문답은 현재 페이지 메모리에서 기사별로 보관한다. 기사를 바꾸면 입력 중인 문장과 실패 상태를 지우고 진행 중인 요청을 취소한다. 초기화는 해당 기사의 대화만 지운다. 새로고침하면 모든 대화가 사라진다.

### 화면 확인

1. 아래 절차로 서버를 켠 뒤 `frontend/`에서 `pnpm dev`를 실행하고 [릴스](http://127.0.0.1:3000/reels)의 **AI에게 질문하기**을 연다. `/toons/{toonId}`에서도 같은 질문을 확인할 수 있다. `pnpm dev:feed`는 모의 피드 전용이라 질문을 사용할 수 없다.
2. 디지털제품여권 기사에 “한국의 소비자용 정보와 EU에서 스마트폰 없이 확인하는 방법은?”을 보낸다. 인용 번호와 정책브리핑 원문, EU 추가 자료의 링크를 각각 대조한다.
3. 해외 기사로 전환한 뒤 “키오스크”를 묻는다. 이전 답변과 링크가 사라지고 근거 부족 안내가 나와야 한다. “센터가 보고서와 호소문을 내는 두 언어는?”을 보내 걸프 인권센터의 추가 자료를 확인한다.
4. 로컬 Spring 서버를 멈춘 채 질문을 보내고 서버를 다시 실행한다. **같은 질문 다시 시도**를 눌러 질문이 중복되지 않는지 확인한다. `pnpm test:chat`은 요청 대기, 전환 직후 돌아온 응답, 초기화와 재시도를 서버 없이 검증한다.

### 로컬 검증

`backend/`에서 [자료 등록 안내](#근거-등록과-색인)의 임시 DB에 예시 기사와 근거를 등록한 뒤 같은 PowerShell 창에서 서버를 실행한다.

```powershell
java -jar $jar @paths
```

다른 PowerShell 창에서 다음 명령으로 기사별 답변을 비교한다.

```powershell
$api = 'http://127.0.0.1:8080/api/toons'
$body = [Text.Encoding]::UTF8.GetBytes('{"question":"키오스크"}')
foreach ($toon in (Invoke-RestMethod -Uri $api).items) {
    Invoke-RestMethod -Method Post -Uri "$api/$($toon.id)/chat" -ContentType 'application/json' -Body $body |
        ConvertTo-Json -Depth 5
}
```

[통합 테스트](../../../backend/src/test/java/io/newstoon/seed/ChatApiTest.java)는 합성 이미지와 대본으로 GMS 게시 경로와 사전 제작본 등록 경로를 검증한다. 별도의 임시 H2와 로컬 HTTP 서버로 실행하므로 실제 키가 필요 없다. 외부 오류는 [테스트 응답기](../../../backend/src/test/java/io/newstoon/ai/UnavailableChat.java)를 주입해 재현한다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=ChatApiTest" test
```
