# SSAFY GMS로 뉴스툰 대본을 생성할 수 있는가

2026-12-15(KST) 기준 · #53 · GMS 모델 목록과 Quickstart는 SSAFY 로그인 후 열람할 수 있다.

**첫 검증 후보는 `gpt-4.1-mini`다.** 공식 예시가 현재 대본 클라이언트와 같은 Chat Completions 경로, 시스템·사용자 메시지, `max_tokens`를 쓴다. 로컬에서 한국어·영어 입력의 4컷 응답을 검증했다. 실제 GMS가 이 조합에서 JSON 객체와 사용량을 반환하는지는 아직 확인하지 못했다. 운영 기본 모델은 지정하지 않았다.

## 용도별 호환표

#59부터 GMS는 관리자가 명시적으로 실행하는 시연 배치의 대본과 본편 이미지에만 허용한다. 문답과 임베딩은 공급자의 기능을 비교하기 위해 표에 남겼다.

지원은 GMS가 해당 용도의 API를 안내한다는 뜻이다. 미지원은 명시한 기능 또는 현재 코드의 제약을 뜻한다. 계정 권한, 문서에 없는 옵션, 실측이 필요한 값은 미확인으로 표시했다. 아래 링크는 모두 확인일 기준 모델별 상세 안내다.

| 용도 | GMS 지원과 모델 ID | POST 경로 | 입력 / 출력 단가¹ | 뉴스툰 적용 범위 |
| --- | --- | --- | --- | --- |
| 컷 이미지 생성 | 지원 · gpt-image-2 | `/images/generations` | 0.08 / 0.3 | [본편 4컷](panel-images.md) · 요청당 1장, 인라인 이미지 응답만 처리 |

¹ 단위는 **Credit/토큰**이다. 각 상세 안내의 입력·출력 표와 토큰 수에 따른 차감 설명을 사용했다. 모델 목록 카드의 단일 숫자는 건당 비용으로 해석하지 않는다.

- **대본**은 GMS 상세 본문에 문맥 128,000·최대 출력 16,384토큰, 같은 페이지 하단에는 약 100만·32,768토큰으로 적혀 있다. [OpenAI 모델 문서](https://developers.openai.com/api/docs/models/gpt-4.1-mini)는 1,047,576·32,768이다. GMS 실효 한도는 미확인이다. 아래 설정은 더 작은 문맥을 기준으로 입력 16,384·출력 2,048만 허용한다. 문맥은 입력과 출력이 공유한다.
- **질의응답**은 [원 공급자 기준](https://developers.openai.com/api/docs/models/gpt-4o-mini) 문맥 128,000·출력 16,384토큰이다. GMS의 별도 상한은 미확인이다. 시스템 지시문, 검색 문단, 이력, 질문을 모두 입력에 포함한다.
- **이미지**는 GMS 예시에 `1024x1024`가 나온다. 입력·출력 토큰 상한, 허용 품질과 장수, [뉴스툰 규격](comic-generation/README.md)인 1080×1920 JPEG 직접 출력은 미확인이다. 서버는 생성 크기와 별개로 최종 JPEG를 변환·검증한다. 모의 서버에서 확인한 `data[0].b64_json` 응답과 크기·품질 조합은 실호출 전 확인이 필요하다.
- **임베딩**은 [원 공급자 기준](https://developers.openai.com/api/reference/resources/embeddings/methods/create/) 입력당 최대 8,192토큰이다. 프로젝트 기본값은 문단당 8,191토큰과 요청당 1개다. GMS 배치 상한은 미확인이다. 결과는 벡터이므로 출력 토큰 한도를 적용하지 않는다.

현재 클라이언트는 gpt-6-luna 안내의 `/responses`와 Quickstart의 Gemini 네이티브 호출을 **미지원**한다. 전자는 `input`과 응답 구조, 후자는 경로·본문과 `x-goog-api-key` 인증을 별도 구현해야 한다. 모델명 변경만으로 전환하지 않는다.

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
- 승인된 환경의 서버에서만 `NEWSTOON_STORYBOARD_API_KEY`와 `NEWSTOON_IMAGE_API_KEY`를 주입하고 `NEWSTOON_GMS_ENABLED=true`로 변경한다. 관리자가 `GMS`를 선택한 요청에서만 실행을 열 수 있다. [로그인](api/auth.md) 후 [관리자 실행 API](api/batch-run.md)를 사용한다.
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
