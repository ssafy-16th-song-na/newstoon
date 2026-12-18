# 기사별 근거 자료 등록과 문단 색인

[검증표](README.md)의 두 기사를 [사전 제작본](../../seed-import.md)이나 배치로 DB에 먼저 등록한다. 그다음 같은 DB에 [evidence.json](evidence.json)을 연결한다. `--import-evidence`는 자료 저장과 문단 색인을 함께 처리한다. 로컬에서만 실행하며 웹 서버를 띄우거나 외부 요청을 보내지 않는다. 질문과 기대 답변 파일은 등록과 색인에서 제외한다.

## 임시 DB에서 재현하기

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

## 문단 검색과 재색인

- **기존 DB**에서 #24로 등록한 자료를 검색하려면 최신 자료 파일로 `--import-evidence`를 다시 실행한다. 테이블은 기동할 때 추가한다. 파일에 포함된 문서의 색인만 다시 만들며 내용이 같으면 문서 ID와 버전을 유지한다. 기존 파일을 수정했다면 갱신한 파일을 사용한다.
- **문단 분할**은 [PassageIndex](../../../backend/src/main/java/io/newstoon/rag/PassageIndex.java)가 담당한다. 각 `passages[]`를 줄바꿈으로 나누고 빈 줄을 건너뛴다. 긴 줄은 최대 512 유니코드 코드 포인트로 자르되 가능하면 후반부의 공백에서 끊는다. 원래 문단 ID와 인용 위치는 유지하고 조각 번호는 1부터 매긴다.
- **로컬 벡터**는 [LocalEmbedding](../../../backend/src/main/java/io/newstoon/rag/LocalEmbedding.java)의 `char-2-3-v1`을 쓴다. NFKC 정규화와 소문자 변환 후 각 단어에서 연속한 두세 글자 조합을 뽑는다. 한 글자 단어는 그대로 쓴다. 등장한 조합만 저장하는 이진 희소 벡터로, GMS 키나 모델 다운로드가 필요 없다.
- **조회**는 내부 메서드 `PassageIndex.search(toonId, question, limit)`로 실행한다. [조회 SQL](../../../backend/src/main/java/io/newstoon/rag/PassageMapper.java)은 현재 기사 차수, 문서 버전, 색인 방식이 일치하는 행만 읽는다. 겹치는 글자 조합이 있는 후보를 코사인 유사도 순으로 반환한다. 동일 점수는 자료 키, 문단 ID, 조각 번호 순이다. 예를 들어 정책 기사에서 “키오스크”로 검색하면 `eu-dpp-devices`가 나온다.
- **갱신**은 문서와 색인을 한 트랜잭션에서 교체한다. 문단을 삭제하면 기존 조각도 사라진다. 파일 처리가 실패하면 기존 문서와 색인을 모두 복원한다. 분할이나 벡터 규칙을 바꿀 때는 `ENCODER` 값을 올리고 재색인한다.

소규모 시연에 맞춰 해당 뉴스툰의 문단만 메모리에서 비교한다. 표현이 다른 동의어를 놓치거나 공통 단어만으로 관련 없는 후보가 나올 수 있다. 점수만으로 답변 가능 여부를 판단하지 않는다. 문답에서 사용할 후보와 출처는 [기사별 근거 검색](README.md#기사별-근거-검색)으로 조회한다. [질문 API](chat.md)에서 검색된 문단과 질문을 대조하고 수치·날짜 등 필요한 근거가 없으면 인용을 생략한다.

다음 명령으로 준비된 문서 4건의 최초 색인, 반복 실행과 복구, 갱신 시 문단 삭제, 기사 정정, 모의 서버 요청 0회와 사용량 기록 0건을 확인한다. 근거가 있는 질문 6개는 테스트에서만 읽고, 예상 문단이 1개면 상위 1개, 2개면 상위 2개를 대조한다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=LocalEmbeddingTest,EvidenceStoreTest" test
```

## 저장과 갱신 규칙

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
