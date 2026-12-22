# 캐릭터·화풍 변형 API

Spring Boot의 공개 기사 한 편을 선택해 네 컷 전체를 바꾼다. [기본 공개본](README.md)은 그대로 남는다. [사전 제작 변형 등록](#사전-제작-변형-등록)과 조회에는 모델이나 API 키가 필요 없다.

| 요청 | 인증 | 동작 |
| --- | --- | --- |
| `GET /api/styles` | 불필요 | [화풍과 등장인물](../comic-generation/presets.json), 기본 조합, 프롬프트 버전, 직접 입력 한도 및 로컬 설정 여부 |
| `GET /api/toons/{toonId}/variants?styleKey=RETRO_COMIC` | 불필요 | 공개 프리셋 완성본만 조회한다. 캐시가 없어도 생성하지 않는다. |
| `POST /api/toons/{toonId}/variants` | [독자 로그인](auth.md) | 준비된 결과를 먼저 찾는다. 없을 때만 설정된 로컬 처리기로 생성한다. |
| `GET /images/variants/{variantId}/01.jpg` | 직접 입력은 작성자만 | 01~04 중 한 장을 가져온다. 한 장이라도 손상되면 네 장 모두 제공하지 않는다. |

## 프론트엔드 연동

릴스의 **화풍 변경** 탭은 Express를 거쳐 Spring Boot에 요청한다. 프론트엔드에서 외부 모델을 호출하지 않는다. 저장본을 확인할 때도 직접 입력 문구는 본문으로만 보낸다.

1. `GET /api/styles`의 `styles`와 `characters`에서 키를 고른다. 기본 조합은 `defaultCharacterIds[styleKey]`이며 `CUSTOM`도 포함한다. `localConfigured`는 포트 설정 여부다. 특정 조합의 지원 여부는 요청 결과로 판단한다.
2. 프리셋 조회 시 기본 조합을 바꾸려면 `?styleKey=RETRO_COMIC&characterIds=BAMI&characterIds=YEONDU`처럼 선택한 순서대로 키를 반복한다. 직접 입력 문구는 URL에 넣지 않는다.
3. 생성 요청은 `Authorization: Bearer <accessToken>`과 `Content-Type: application/json`을 사용한다. 다음 두 본문 중 하나를 보낸다. `characterIds`는 생략할 수 있다. 지정한다면 중복 없이 한 명 이상이어야 한다.

```json
{"styleKey":"RETRO_COMIC","characterIds":["BAMI","YEONDU"]}
```

```json
{"styleKey":"CUSTOM","customPrompt":"안경 쓴 고양이 기자, 연필 스케치"}
```

4. 기존 완성본은 200과 `cached: true`, 새로 저장한 버전은 201과 `cached: false`를 반환한다. 응답의 `variantId`와 `toonId`는 문자열이다. `styleKey`, `characterIds`, `sourceRevision`, `promptVersion`, `generationSource`와 피드 상세 형식의 `cuts` 네 개가 함께 온다. 해외 기사의 수정 차수는 null일 수 있다.
5. 직접 입력 이미지는 같은 독자의 인증 헤더를 붙여 받아야 한다. 브라우저에서는 fetch로 받은 Blob을 표시하고 교체할 때 객체 URL을 해제한다. 네 장을 모두 받기 전까지 현재 컷을 유지한다. 기사 이동이나 로그아웃 전 요청의 응답은 적용하지 않는다. 원본으로 돌아갈 때는 기본 피드의 컷을 사용한다.

| HTTP | 코드 | 화면 처리 |
| --- | --- | --- |
| 400 | `INVALID_PARAMETER` | 기사 ID, 화풍, 캐릭터 또는 직접 입력을 수정한다. |
| 401 | 인증 오류 | 다시 로그인한다. |
| 404 | `TOON_NOT_FOUND` | 비공개 기사, 만료된 이미지 또는 타인의 직접 입력 결과다. |
| 409 | `VARIANT_UNAVAILABLE` | 준비되지 않은 조합, 처리기 미설정·미지원 또는 생성 중 기사 정정이다. |
| 429 | `CUSTOM_LIMIT_EXCEEDED` | 한국 시간으로 다음 날 새 직접 입력을 시도한다. 기존 결과는 계속 조회할 수 있다. |
| 502 | `VARIANT_GENERATION_FAILED` | 로컬 처리기 연결 또는 출력 검증에 실패했다. 유료 모델로 대체하지 않는다. |

## 화면 확인

1. 아래 절차로 공개 기사 한 편에 사전 제작본을 등록한다. [로컬 실행 가이드](../../README.md#로컬-실행)에 따라 두 서버를 실행한다.
2. [릴스](http://127.0.0.1:3000/reels)에서 해당 기사의 세 번째 컷을 연다. **화풍 변경**을 누르면 자동 재생이 멈춘다. 비회원으로 첫 컷 미리보기에서 화풍을 선택해 같은 컷에서 그림이 바뀌는지 확인한다. **4컷 모아보기**와 **오리지널**도 확인한다.
3. **화풍 선택**에는 오리지널과 현재 기사의 화풍이 보인다. 각 프리셋의 기본 인물 조합은 API에서 처리한다. 로컬 처리가 꺼지면 준비된 화풍만 표시하고 직접 입력은 로그인 후 본인의 **저장본 찾기**만 가능하다.
4. 직접 입력 후 로그인한다. 입력이 유지되고 자동으로 요청하지 않는지 확인한다. 로컬 처리기 사용 시 **생성 요청**은 시도할 수 있다는 뜻이다. 409 응답은 해당 조합의 이용 불가 안내로, 502 응답은 **다시 시도**로 이어진다. 두 경우 모두 지금 읽는 기사의 컷을 유지한다.
5. 요청 중 다른 기사를 열거나 로그아웃하면 늦은 응답을 적용하지 않는다. 원본 복귀나 화면 이동은 브라우저의 전환을 중단한다. 서버가 이미 생성을 마쳤다면 저장과 일일 한도 반영은 유지된다.

`frontend/`에서 `pnpm test:variants`로 조회 순서, 응답 검증, 인증과 오류 복구를 모델 없이 테스트한다.

## 사전 제작 변형 등록

[원문과 기본 네 컷](../seed-import.md)을 먼저 등록한다. 별도 폴더에 검수된 변형 한 편의 `storyboard.json`, `01.jpg`~`04.jpg`와 아래 `variant.json`을 넣는다. 공개 프리셋만 등록할 수 있다. 현재 기사 출처·차수·근거, 캐릭터 설정, 화풍과 프롬프트 버전이 일치해야 한다. 이미지는 [네 컷 저장 규격](../news-toon-batch.md#본편-이미지-생성과-조회)을 따른다.

```json
{"generationSource":"PREGENERATED","promptVersion":"v2"}
```

같은 로컬 H2 파일을 쓰는 앱을 종료하고 `backend/`에서 실행한다. 기본본 등록 때와 같은 DB와 업로드 루트를 사용한다.

```powershell
.\mvnw.cmd -B -ntp package
java -jar target/newstoon-api-0.1.0-SNAPSHOT.jar --import-variant=./variants/retro
```

다시 등록하면 기존 `variantId`를 반환한다. 원문 정정이나 버전 변경 후에는 이전 이미지 URL도 만료된다. 기존 파일은 자동 삭제하지 않는다.

## 시연용 화풍 9세트 복원

별도 로컬 묶음 `newstoon-demo-20-variants.zip`을 빈 폴더에 푼다. #61의 원본 20편과 #63의 근거 자료도 포함하므로 이전 묶음 없이 복원할 수 있다. 원문, 이미지, DB는 Git에서 관리하지 않는다.

| 릴스 검색어 | 원본 폴더 | 기본 조합으로 선택할 수 있는 화풍 |
| --- | --- | --- |
| 온누리상품권 | `seed/policy/market` | 생활 웹툰, 시트콤풍, 레트로풍 |
| 청년 농부 | `seed/policy/farm` | 생활 웹툰, 시트콤풍, 레트로풍 |
| 라자브 | `seed/global-voices/rajab` | 파스텔풍, 시트콤풍, 레트로풍 |

`variants/<공급원>/<기사>/<화풍 키>/`마다 위의 여섯 파일을 둔다. 콘티의 기사 근거, 기승전결과 대사는 원본과 같다. 생활 웹툰·시트콤풍·레트로풍은 민지와 시장 상인, 파스텔풍은 밤이와 연두가 등장한다. 해외 편에서는 두 캐릭터가 기록을 읽는 독자이고 사건 설명은 원본 내레이션을 유지한다. 각 컷은 글자를 넣지 않은 1080×1920 JPEG다. 출처와 이용 조건은 각 기사의 `article.json`, 제작 프롬프트는 묶음의 `prompts.md`에서 확인한다.

JDK 21로 빌드한 JAR를 압축을 푼 폴더의 `seed`, `variants`, [verify-variants.mjs](verify-variants.mjs) 옆에 복사한다. H2를 열어 둔 서버를 종료한 뒤 해당 폴더에서 PowerShell과 Node.js 24로 실행한다.

```powershell
$env:NEWSTOON_DB_PATH = "./db/news"
$env:NEWSTOON_UPLOAD_ROOT = "./uploads"
$env:NEWSTOON_GMS_ENABLED = "false"
$env:NEWSTOON_VARIANT_LOCAL_PORT = "0"
$jar = "./newstoon-api-0.1.0-SNAPSHOT.jar"
$paths = @(node verify-variants.mjs --paths)
if ($LASTEXITCODE -ne 0 -or $paths.Count -ne 9) { throw "화풍 묶음을 확인하세요." }
java -jar $jar --import-seed=./seed
if ($LASTEXITCODE -ne 0) { throw "원본 등록 실패" }
foreach ($dir in $paths) {
    java -jar $jar "--import-variant=$dir"
    if ($LASTEXITCODE -ne 0) { throw "화풍 등록 실패 $dir" }
}
java -jar $jar --server.address=127.0.0.1
```

같은 폴더에서 새 터미널을 열고 `node verify.mjs`로 원본 80장을, `node verify-variants.mjs`로 기본 조합 80개를 검증한다. 후자는 세트별 JPEG 순서와 해시를 확인하고 기사 URL로 대상을 찾아 9개 ID와 이미지 36장을 대조한다. 나머지 71개 조합은 409를 반환해야 한다. 서버를 종료하고 등록을 반복했을 때 9개 ID가 같고 업로드 폴더의 JPEG가 총 116장이면 된다. 검증은 빈 DB에서 시작한 시연본 기준이다.

[릴스](http://127.0.0.1:3000/reels)에서 위 검색어별로 **화풍 변경**을 열고 3컷에서 각 화풍과 **오리지널**을 번갈아 누른다. 대사와 컷 번호는 유지된다. **디지털제품여권**처럼 추가 화풍이 없는 기사에는 원본만 볼 수 있다는 안내가 보인다.

## 선택적 로컬 처리기

기본값 `NEWSTOON_VARIANT_LOCAL_PORT=0`에서는 신규 생성이 꺼진다. 로컬 모델을 별도로 준비한 경우에만 신뢰하는 처리기의 포트를 지정한다. 서버는 `http://127.0.0.1:{port}/variants`에 JSON을 한 번 POST한다. 인증 토큰이나 GMS 키를 전달하지 않고, 프록시와 리디렉션을 사용하지 않는다. 요청에 주소나 모델을 지정할 수 없다.

- 입력에는 서버가 구성한 [대본 규격](../comic-generation/contract.schema.json)의 `request`와 `promptVersion`만 들어간다. 기사 근거와 직접 입력 키워드는 데이터로 취급한다.
- 처리기는 지원하지 않는 조합에 409 또는 422를 반환한다. 성공 시 200 응답에 `generationSource` 값 `LOCAL`, 요청과 같은 `promptVersion`, 규격의 `storyboard` 객체, 순서대로 인코딩한 JPEG 네 장의 Base64 문자열 배열 `images`를 담는다. 응답 상한은 10 MiB, 연결 제한은 2초, 읽기 제한은 60초다.
- `NEWSTOON_VARIANT_PROMPT_VERSION`의 기본값은 `v2`다. 처리기나 생성 규칙이 달라지면 이 값을 변경하고 사전 제작본의 버전도 확인한다.

## 저장과 검증

`newstoon_variant`에 기본본과 분리해 네 컷의 표시 데이터와 파일 묶음을 저장한다. 캐시 키는 기사 ID, 차수가 포함된 원문 정보, 화풍·말투, 순서가 있는 캐릭터 전체 설정과 프롬프트 버전을 반영한다. 직접 입력은 소유자까지 구분하고 원문 프롬프트 전용 컬럼은 두지 않는다.

직접 입력은 유니코드 NFC 정규화와 연속 공백 정리 후 1~60자다. 글자와 숫자, 일반 공백, 쉼표, 가운뎃점, 붙임표를 허용하고 글자나 숫자가 하나 이상 필요하다. 한국 시간 하루 3회로 제한한다. `variant_daily`에는 완성본 저장과 같은 트랜잭션에서 성공한 신규 직접 입력만 반영한다. 재조회와 실패는 차감하지 않는다.

`backend/`에서 `.\mvnw.cmd -B -ntp "-Dtest=VariantApiTest,LocalVariantApiTest" test`로 임시 H2, 합성 이미지와 루프백 테스트 처리기를 사용한 HTTP 검증을 실행한다. 이 테스트에서는 실제 모델을 실행하지 않는다.
