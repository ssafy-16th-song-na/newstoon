# GMS 설정과 호환성

## GMS와 공공데이터포털 키 설정

기본 개발·CI·테스트 데이터 복원은 키 없이 실행합니다. 개인 키가 필요할 때만 [빈 양식](../backend/config/application-secrets.example.yml)을 복사하세요. 아래 명령은 저장소 루트에서 실행하며 기존 개인 파일이 있으면 유지합니다.

```powershell
if (!(Test-Path -LiteralPath ./backend/config/application-secrets.yml)) {
    Copy-Item -LiteralPath ./backend/config/application-secrets.example.yml -Destination ./backend/config/application-secrets.yml
}
```

1. `backend/config/application-secrets.yml` 맨 위의 `NEWSTOON_GMS_API_KEY`에 GMS 키, `NEWSTOON_POLICY_SERVICE_KEY`에 공공데이터포털 정책뉴스 인증키를 따옴표 안에 입력합니다. 사용하지 않는 키는 비워 둡니다.
2. 필요할 때만 기사 문답은 `NEWSTOON_CHAT_ENABLED`, 관리자 시연 배치는 `NEWSTOON_GMS_ENABLED`를 켭니다. 두 기능 모두 기본값은 `false`입니다. 배치의 이미지 모델·크기·품질은 [팀 계정의 지원 옵션](gms-compatibility.md)과 맞는지 확인하세요.
3. [개발 서버 실행 안내](../README.md#개발-서버-개별-실행)에 따라 `backend/`에서 서버를 다시 시작합니다. 기본 `local` 프로필은 현재 작업 폴더의 `config/application-secrets.yml`을 읽습니다. 경로를 바꾸려면 `NEWSTOON_SECRETS_FILE`에 절대 경로를 지정하세요. 같은 이름의 환경변수가 파일보다 우선합니다. 양식에서 대본·이미지·문답은 공통 키를 참조하며 `NEWSTOON_STORYBOARD_API_KEY`, `NEWSTOON_IMAGE_API_KEY`, `NEWSTOON_CHAT_API_KEY`를 각각 지정할 수도 있습니다.

**배포** 시 예시 파일의 키는 비워 두고 개인 파일은 Git, ZIP, JAR에 포함하지 마세요. `local` 외 프로필은 이 개인 파일을 자동으로 읽지 않습니다. 배포 서버의 환경변수로 용도별 설정을 주입하거나, 같은 양식을 서버 외부 파일로 마운트하고 `SPRING_CONFIG_ADDITIONAL_LOCATION=file:/run/secrets/application-secrets.yml`을 지정합니다. 테스트 전용 실행기는 유료 기능을 끈 상태로 실행합니다.

## AI 용도별 설정과 요청 한도

[설정 코드](../backend/src/main/java/io/newstoon/ai/AiSettings.java)는 `NEWSTOON_<용도>_<항목>`을 읽습니다. 서버는 키 없이 시작할 수 있습니다. GMS 실행을 열 때 대본·이미지 설정을 모두 검사합니다. 각 용도의 키는 [서버 전용 설정](#gms와-공공데이터포털-키-설정)에만 두세요.

| 용도 | 현재 적용 범위 | 전용 설정과 기본값 |
| --- | --- | --- |
| `STORYBOARD` | 한국어 4컷 대본, JSON 객체 응답 | 입력 16,384, 출력 2,048토큰 |
| `CHAT` | 외부 모델용 설정과 대화 이력 검사. 기사별 로컬 문답은 사용하지 않음 | 입력 16,384, 출력 2,048토큰 |
| `IMAGE` | 본편 4컷 생성 | `MAX_IMAGES` 기본 1장. `SIZES`와 `QUALITIES`에는 공급자가 허용하는 값을 쉼표로 구분해 지정 |
| `EMBEDDING` | 외부 모델의 문단별 입력 검사 전용. [로컬 문단 색인](api/rag/README.md#근거-등록과-색인)은 이 설정을 사용하지 않음 | `MAX_INPUT_TOKENS` 기본 8,191, `MAX_BATCH_SIZE` 기본 1개 |

- 공통 설정은 `API_KEY`, `MODEL`, `PROVIDER`, `BASE_URL`, `TIMEOUT_SECONDS`(기본 60초)입니다. GMS 실행에서는 대본과 이미지 모두 [호환표](gms-compatibility.md)의 GMS 기본 주소를 명시해야 합니다. 다른 공급자나 임의의 주소는 거절합니다.
- 대본·문답은 `MAX_INPUT_TOKENS`, `MAX_OUTPUT_TOKENS`를 지정할 수 있습니다. [출력 옵션](https://docs.spring.io/spring-ai/reference/api/chat/openai-chat.html)은 모델에 맞춰 `OUTPUT_PARAMETER`에 `MAX_COMPLETION_TOKENS`(기본) 또는 `MAX_TOKENS` 중 하나를 지정합니다. [SSAFY GMS 호환표와 검증 절차](gms-compatibility.md)에서 모델별 경로, 토큰 단가, 대본 설정 예시와 실호출 전에 확인할 항목을 볼 수 있습니다.
- [입력량 계산](../backend/src/main/java/io/newstoon/ai/TokenBudget.java)은 [텍스트 대화 추정 방식](https://developers.openai.com/cookbook/examples/how_to_count_tokens_with_tiktoken/)에 따라 역할과 메시지 구분자까지 포함합니다. 대본의 지시문·스키마·기사와 문답의 이전 대화 모두 검사합니다. `CONTEXT_WINDOW` 및 라이브러리가 아는 모델 문맥 한도에서 출력 예약량을 뺀 값과 입력 상한 중 작은 값을 사용합니다. 임베딩은 출력 예약 없이 문단별로 검사합니다.
- `ENCODING` 기본값 `AUTO`는 JTokkit의 모델명 매핑을 사용합니다. 등록되지 않은 별칭은 텍스트를 UTF-8 바이트 수로 보수적으로 계산해 한국어 입력이 일찍 차단될 수 있습니다. 공급자 사양에 맞게 `O200K_BASE` 또는 `CL100K_BASE`와 `CONTEXT_WINDOW`를 지정하세요. 사전 추정과 공급자의 사용량은 다를 수 있습니다. [호출별 사용량과 기사별 예상 비용](ai-usage.md)은 전송 시도의 단가로 계산합니다. [실행별 한도와 차단 사유](ai-usage.md#실행별-한도와-차단-사유)는 같은 H2 파일에 저장된 전송 기록을 기준으로 확인합니다.

기본 개발·CI에는 별도 설정이 필요 없습니다. 시연을 준비할 때 다음 한도와 [대본·이미지 설정](gms-compatibility.md)을 갖추고, 승인된 시연 동안만 서버에서 `NEWSTOON_GMS_ENABLED=true`로 변경하세요.

```dotenv
NEWSTOON_GMS_ENABLED=false
NEWSTOON_GMS_MAX_ARTICLES=1
NEWSTOON_GMS_MAX_IMAGES=4
```

한 실행에서는 기사 한 건의 대본 1회와 본편 1~4번을 각각 한 번씩 전송할 수 있습니다. 호출 횟수만으로 청구액을 보장할 수 없습니다. 별도 금액 상한이 필요한 경우 `NEWSTOON_GMS_CREDIT_CAP`에 값을 설정하세요. 현재는 팀 잔액과 최대 차감액을 검증할 수 없어 상한이 설정된 실행을 첫 호출 전에 `CREDIT_UNVERIFIED`로 차단합니다.

권한 누락은 `ADMIN_REQUIRED`, 서버 비허용은 `GMS_DISABLED`, 실행 한도 누락·오류는 `INVALID_RUN_LIMIT`입니다. 모의 실행의 외부 호출은 `MODE_MISMATCH`, 같은 실행의 대본 재전송은 `LIMIT_EXCEEDED`로 거절합니다.

키·모델 누락은 `MODEL_NOT_CONFIGURED`, 잘못된 수치·주소는 `INVALID_CONFIGURATION`, 미지원 옵션은 `UNSUPPORTED_OPTION`, 입력 초과는 `INPUT_LIMIT_EXCEEDED`로 구분합니다. 모두 전송 전에 중단하며 원문과 근거를 임의로 자르지 않습니다. Spring AI 2.0.1의 빈 응답 경고에 프롬프트가 노출될 수 있어 `OpenAiChatModel` 클래스의 로그를 껐습니다.

`backend/`에서 다음 명령으로 실행 권한과 모드, 대본·문답 분리, 입력 경계, 이미지·임베딩 옵션과 국내외 대본 검증을 실행합니다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=GenerationPolicyTest,Ai*Test,Storyboard*Test,Panel*Test" test
```

## 이전본의 외부 서비스 설정

이 저장소는 기본 설정으로 로컬 모의 응답을 사용합니다. 계정 전용 모델 표와 이용 한도는 이전 대상에서 제외했습니다. 실제 호출 전에 사용 중인 계정의 모델 지원 여부와 가격을 확인하세요. 코드의 비용 계산 값은 테스트와 과거 검증 조건을 재현하기 위한 값입니다.

## 시연 배치 설정 예시

개발·CI는 별도 설정 없이 `MOCK`을 사용한다. 아래는 시연 준비용 예시다. [실행 정책](../backend/src/main/java/io/newstoon/ai/GenerationPolicy.java)은 대본과 이미지 두 용도의 설정을 첫 전송 전에 검사한다.

```dotenv
NEWSTOON_GMS_ENABLED=false
NEWSTOON_GMS_MAX_ARTICLES=1
NEWSTOON_GMS_MAX_IMAGES=4
NEWSTOON_IMAGE_PROVIDER=OPENAI_COMPATIBLE
NEWSTOON_IMAGE_BASE_URL=https://gms.ssafy.io/gmsapi/api.openai.com/v1
NEWSTOON_IMAGE_MAX_IMAGES=1
NEWSTOON_STORYBOARD_PROVIDER=OPENAI_COMPATIBLE
NEWSTOON_STORYBOARD_BASE_URL=https://gms.ssafy.io/gmsapi/api.openai.com/v1
NEWSTOON_STORYBOARD_MODEL=gpt-4.1-mini
NEWSTOON_STORYBOARD_OUTPUT_PARAMETER=MAX_TOKENS
NEWSTOON_STORYBOARD_CONTEXT_WINDOW=128000
NEWSTOON_STORYBOARD_ENCODING=O200K_BASE
NEWSTOON_STORYBOARD_MAX_INPUT_TOKENS=16384
NEWSTOON_STORYBOARD_MAX_OUTPUT_TOKENS=2048
```

- 이미지 모델과 허용 규격을 확인해 `NEWSTOON_IMAGE_MODEL`, `NEWSTOON_IMAGE_SIZES`, `NEWSTOON_IMAGE_QUALITIES`를 직접 지정한다. 크기와 품질은 각각 쉼표로 구분한다. 실행당 본편 4장, 요청당 1장이다. 동일 실행에서 각 컷을 한 번만 전송한다. 재시작할 때도 [이전 전송 기록](ai-usage.md#실행별-한도와-차단-사유)에서 완료·미확정 단계를 확인한다.
- 승인된 환경의 서버에서만 `NEWSTOON_STORYBOARD_API_KEY`와 `NEWSTOON_IMAGE_API_KEY`를 주입하고 `NEWSTOON_GMS_ENABLED=true`로 변경한다. 관리자가 `GMS`를 선택한 요청에서만 실행을 열 수 있다. [로그인](api/auth.md) 후 [관리자 실행 API](api/admin-console.md#배치-실행-요청)를 사용한다.
- 위 표의 경로는 모두 이 기본 주소 뒤에 붙인다. [텍스트 클라이언트](../backend/src/main/java/io/newstoon/ai/AiTextClient.java)가 `/chat/completions`와 `Authorization: Bearer <GMS 팀 키>`를 붙인다. 대본·이미지 주소가 하나라도 누락되거나 예시와 다르면 실행을 거부한다. 설정을 바꾼 뒤에는 서버를 다시 시작한다.
- `MAX_TOKENS`는 GMS의 이 모델 예시를 재현한다. [Chat Completions 명세](https://developers.openai.com/api/reference/resources/chat/subresources/completions/methods/create/)에서 권장하는 `max_completion_tokens`는 #52의 기본 옵션이다. 둘을 동시에 보내지 않는다. 인코딩은 요청 전 추정에만 쓰며 공급자의 청구량과 다를 수 있다.
- 대본은 `response_format.type=json_object`와 [JSON 생성 지시](comic-generation/storyboard.prompt.md)를 함께 보낸다. JSON 문법을 만족해도 컷 수나 근거가 틀릴 수 있어 [서버 검증](../backend/src/main/java/io/newstoon/storyboard/StoryboardContract.java)을 유지한다. 실패 시 같은 실행에서 대본을 재전송하거나 사전 제작물로 대체하지 않는다.

## 재현 방법과 확인 결과

### 로컬 및 CI

`backend/`에서 아래 명령을 실행한다. 네트워크 전송 검증에는 임시 포트의 `127.0.0.1`과 가짜 키를 쓴다. 실제 모델이 답을 생성하거나 크레딧을 차감하지 않는다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=GenerationPolicyTest,GmsRun*Test,Ai*Test,StoryboardGeneratorTest" test
```

1. [StoryboardGeneratorTest](../backend/src/test/java/io/newstoon/storyboard/StoryboardGeneratorTest.java)에서 [온누리 정책 예시](comic-generation/examples/onnuri.json)와 [Global Voices 영문 사례의 한국어 대본](../backend/src/test/resources/storyboard/global-voices.json)을 각각 일반 경로와 GMS 경로로 실행한다. 전송 방식, 전체 경로, Bearer, 모델 ID, JSON 옵션, 출력 한도와 4컷을 검사한다. 한국어 할인 한도와 조기 종료 조건, 영어 근거와 한국어 자막, 원저자 연결을 확인했다.
2. 같은 테스트에서 HTTP 400·401·403·429·503을 재현했다. 각 요청은 1회로 끝났고 호출자는 공급자 본문이나 예외 체인 없이 `REQUEST_FAILED`를 받았다. 이 코드만으로 실제 HTTP 상태를 역추정할 수 없다.
3. [AiTextClientTest](../backend/src/test/java/io/newstoon/ai/AiTextClientTest.java)에서 [Spring AI의 `chatResponse()`](https://docs.spring.io/spring-ai/reference/api/chatclient.html)로 본문과 토큰 수를 함께 확인했다. 17·9·26과 명시된 0·0·0은 각 값이 유지되고, `usage` 자체가 없으면 `EmptyUsage`가 된다. [호출 기록](ai-usage.md)은 사용량 누락 시 비용을 미확인으로 남긴다. 사용량을 얻기 위해 다시 호출하지 않는다.
4. [GenerationPolicyTest](../backend/src/test/java/io/newstoon/ai/GenerationPolicyTest.java)로 키 없는 기동, 권한·서버 허용 여부, 실행 한도, 모드 혼합과 잘못된 주소를 검사한다. 모의 실행은 공개 출처가 없고 실제 사용량을 기록하지 않는다.

### 승인 후 GMS 확인 절차

이번 점검은 공식 문서 열람과 모의 호출까지 진행했다. 실호출용 키와 호출 예산이 준비된 환경이 없어 실제 요청은 보내지 않았다.

1. 팀의 모델 접근 권한, 최신 단가와 만료 시각을 확인하고 호출 횟수와 예산을 정한다. 다른 작업이 없는 시간에 시작 잔액을 확인한다. 키·계정 정보·요청 전문·응답 원문은 로그, 이슈, MR에 남기지 않는다.
2. 관리자 실행 경로가 연결되면 로컬 시연 환경에 위 설정을 적용한다. 테스트의 두 입력 구조를 따르되 기사와 출처 정보는 합성 사례로 바꾼다. 예를 들어 한국어는 “가상시 도서관은 5월 2일 문을 연다. 첫날은 무료다.”, 영어는 “The fictional town opens its library on May 2. Entry is free on opening day.”를 쓴다. 언어별로 각각 승인한 별도 실행에서 한 번씩만 요청한다.
3. 승인된 실행을 [대본 생성기](../backend/src/main/java/io/newstoon/storyboard/StoryboardGenerator.java)에 전달한다. `chatResponse()` 한 건에서 `getResult().getOutput().getText()`와 `getMetadata().getUsage()`를 읽는다. `StoryboardContract.parse` 통과, 기승전결 네 컷, 한국어 자막과 근거 일치를 각각 확인한다.
4. 입력·출력·합계 토큰과 전후 잔액 차이를 비교한다. 동시 사용이나 사용량 누락으로 대조가 불가능하면 비용을 미확인으로 둔다. 확인 날짜, 모델 ID, 옵션, 합격 여부와 익명화한 수치만 남긴다.
5. 400이면 모델과 옵션을, 401·403이면 인증과 권한을, 429이면 잔액과 호출 제한을 확인한다. 5xx 또는 시간 초과 시 중복 과금 여부부터 확인한다. 잘린 응답과 스키마 위반은 실패로 처리한다. 오류를 만들기 위해 실제 한도를 소진하지 않는다. 실패 시 자동 재시도하거나 다른 유료 공급자로 전환하지 않는다.
