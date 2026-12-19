# 1차 기능 로컬 통합 검증

Spring Boot와 Vue를 연결해 같은 피드를 관리자와 독자 입장에서 확인한다. 필요한 환경은 JDK 21, Node.js 24, pnpm 11과 PowerShell이다. 아래 절차는 외부 수집 키와 GMS 없이 실행할 수 있다.

## 1. 공개본 보존 검사

`backend/`에서 실행한다. 전체 `.\mvnw.cmd -B -ntp verify`와 GitLab CI에도 포함된다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=FeedApiTest#duplicateSeedAndMockJobsPreserveBothPublicToons" test
```

[통합 테스트](../backend/src/test/java/io/newstoon/seed/FeedApiTest.java)는 임시 H2와 업로드 폴더를 사용한다. 국내외 시드 재등록 직후, 이미지 저장 실패 직후, 두 공급원 각각의 MOCK 성공 직후에 HTTP로 목록과 상세 JSON, JPEG 8장의 바이트를 처음과 비교한다. 테스트가 임시 경로에 파일을 만들어 폴더 생성을 막으므로 로그에 `images STORAGE_FAILED`가 한 번 나타난다. 최종 테스트 실패와 오류는 모두 0이어야 한다. 실제 업로드 폴더를 변경해 실패를 유도하지 않는다.

## 2. 화면용 데이터 준비

1. `backend/`에서 아래 명령으로 두 기사에 맞는 [RAG 예시](api/rag/storage.md)를 생성한다. 본문과 해외 크레딧은 합성 자료이며 그림은 도형 JPEG다.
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

## 3. 관리자 실행부터 피드 재조회까지

| 순서 | 조작 | 통과 기준 |
| --- | --- | --- |
| 1 | [관리자 배치](http://127.0.0.1:3000/admin/batch)에서 정책브리핑과 Global Voices를 각각 MOCK으로 실행하고 두 ID를 적는다. | 각 실행이 모의 완료, 이미지 4/4, 전송 0회로 끝난다. |
| 2 | 공지를 게시하고 상단에 고정한다. 새 탭의 [홈](http://127.0.0.1:3000)에서 독자로 가입한다. | 홈 공지가 보이고 관리자 회원 검색에 해당 독자가 나온다. |
| 3 | 좋아요, 저장함, 댓글 작성·삭제를 확인한다. 테스트 독자를 정지하고 다시 해제한다. | 정지 시 다음 인증 요청과 새 로그인이 거절된다. 해제 후 새로 로그인하면 저장함이 복구된다. |
| 4 | 국내에서 EU 코드 위치를 묻고 해외 기사에서 같은 질문을 반복한다. 해외에서 센터가 보고서를 내는 두 언어를 묻는다. | 국내에서 EU 집행위원회를 인용한다. 해외에서는 첫 질문에 근거 부족, 두 번째에 영어·아랍어와 걸프 인권센터 출처가 나온다. |
| 5 | 관리자 실행 이력에서 앞의 ID 둘을 다시 열고 홈을 새로고침한다. | 공급원과 결과가 유지되고 새 공개본 링크는 없다. 피드에는 처음과 같은 두 건만 남는다. |
| 6 | 두 기사에서 4컷 판을 열고 3컷을 고른다. [사전 제작 변형](api/variants.md)이 있으면 인물과 화풍을 선택한다. | 3컷으로 복귀한다. 준비된 버전만 네 장 모두 전환되며 기사 출처가 유지된다. |
| 7 | [목록](http://127.0.0.1:8080/api/toons)의 각 ID로 프론트의 `/toons/{id}`를 연다. | 표지 → 본편 1~4컷 → 마무리와 출처가 순서대로 보인다. 원제, 발행처 또는 저자, 날짜, 원문과 이용 조건 링크, 재구성 표시를 대조한다. |

## 4. 실패와 복원

- 두 서버를 종료하고 같은 시점의 `db/`와 `uploads/`를 한 쌍으로 백업한다. 복원은 새 폴더에 두 디렉터리를 함께 복사하고 `$root`를 복사 위치로 설정한 뒤 `$paths`를 다시 만들어 시작한다. 실행 ID와 피드, 이미지 8장을 확인하고 재로그인한다. `target/`은 Maven clean으로 지워지므로 보존할 자료는 밖에 둔다.
- 백업 없이 시드만 있다면 새 DB에 시드, 근거, 준비된 변형 순서로 다시 등록한다. 회원·반응·배치 이력은 시드로 복구되지 않는다. 이미지 오류가 나면 DB와 업로드 경로, 파일 존재 여부, 쓰기 권한을 점검한다.
- 실제 GMS는 키와 예산을 별도로 승인받았을 때만 [실행 절차](api/batch-run.md)를 따른다. 미등록 기사 최대 한 건으로 실행 ID, 새 공개본 ID와 네 컷 노출을 추적한다. 미실행·후보 없음·차단·실패와 MOCK 완료는 실호출 성공에서 제외한다.
- [사용량](ai-usage.md)이 `UNKNOWN`이면 비용 미확인으로 기록한다. `PENDING`이나 `REQUEST_FAILED`가 남으면 실행 ID와 실패 단계를 보존하고 공급자 미수신을 확인하기 전에는 재전송하지 않는다.
