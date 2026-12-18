# 본편 4컷 이미지 생성과 조회

## 배치에서 사용하기

[대본 생성기](../backend/src/main/java/io/newstoon/storyboard/StoryboardGenerator.java)와 [이미지 서비스](../backend/src/main/java/io/newstoon/image/PanelImages.java)에 같은 실행 객체를 전달한다. 아래 예시는 배치 내부의 호출 순서다.

```java
var document = storyboardGenerator.generate(run, decision, styleKey, characterIds);
var stored = panelImages.generate(run, document, size, quality);
```

- **MOCK**은 `GenerationPolicy.Run.mock()`으로 시작하고 크기와 품질에 `null`을 넘긴다. 컷 순서를 구분할 수 있는 고정 그림 4장을 `mock/<generationId>/`에 저장한다. 외부 호출과 사용량 기록이 없고 `stored.imageUrls()`는 빈 목록이다. 피드에 등록하지 않는다.
- **GMS**는 관리자 요청으로 승인한 `Run`과 해당 실행이 반환한 대본 객체를 그대로 사용한다. [서버 설정](gms-compatibility.md)에 허용한 크기와 품질을 넘긴다. 원문 근거, 대사, 표지와 출처 슬라이드는 이미지 요청에 넣지 않는다. [장면 템플릿](comic-generation/panel-image.prompt.md)의 첫 블록에 공통 배경과 화풍, 해당 컷의 등장인물 외형과 행동을 넣는다. 참조 파일 첨부는 지원하지 않아 참조 키가 필요한 컷이 있으면 첫 이미지 전송 전에 중단한다.
- **사전 제작본**은 [로컬 등록 명령](seed-import.md)에서 `NewsToonPublisher.publishPrepared`에 1~4번 JPEG 바이트를 순서대로 넘긴다. 모델 호출이나 재인코딩 없이 동일한 저장 검사를 통과해야 한다.

## 비용과 실패 처리

이미지 요청은 `POST /images/generations`에 `model`, `prompt`, `size`, `quality`, `n=1`을 보낸다. 1번부터 4번까지 순차 처리한다. `data`에 한 장의 `b64_json`이 필요하다. 응답 본문 한도는 18 MiB다. 외부 URL 다운로드, 리디렉션, 실패 시 대체 이미지와 자동 재전송은 허용하지 않는다. 실제 GMS가 허용하는 크기·품질·응답 형태와 그림의 일관성은 과금 시연 전에 별도로 확인한다.

각 전송 전후로 [사용량](ai-usage.md)을 기록한다. 잘못된 그림이라도 응답에서 받은 토큰은 남기고 알 수 없는 비용은 미확인으로 둔다. 전송·파일 오류는 `PanelException.reason()`과 `cutNo()`로 구분한다. 0은 묶음 준비나 확정 실패다. 예를 들어 3번 컷이 손상되면 처음 두 장을 정리하고 4번을 요청하지 않는다. 같은 실행에서 생성을 다시 시작할 수 없다. 재시작 후에도 [실행 기록](ai-usage.md#실행별-한도와-차단-사유)으로 중복 전송을 막는다. 실패한 실행의 검증 완료분은 H2에 별도로 보관하고 [관리자 재실행](api/batch-run.md)에서 재사용한다.

## 저장과 공개

1. 원본 PNG·JPEG는 최대 12 MiB, 1,200만 픽셀, 높이 4,096px, 가로세로 비율 1:1에서 1:2까지 허용한다. 장면을 자르지 않고 전체를 맞춘다. 남은 세로 공간은 위 25, 아래 15의 비율로 배분한다. JPEG 품질은 0.88에서 시작해 용량이 넘으면 로컬에서만 0.82, 0.76, 0.70 순서로 낮춘다.
2. `NEWSTOON_UPLOAD_ROOT`의 기본값은 서버 작업 디렉터리 기준 `./uploads`다. 서버 전용 폴더를 사용한다. `.staging` 아래에서 4장 모두 **불투명 sRGB JPEG, 1080×1920, 각각 1,572,864바이트 이하**인지 디코딩해 검사한다. 완성된 폴더를 같은 파일시스템에서 한 번에 옮긴다. 기존 생성본을 덮어쓰지 않는다.
3. GMS와 사전 제작본은 `/images/toons/<generationId>/01.jpg`부터 `04.jpg`까지 상대 URL을 반환한다. 파일 묶음 ID는 사용량의 생성 요청 ID와 별개다. 배치(#9) 또는 사전 제작 등록 명령이 대본과 URL 네 개를 같은 뉴스툰으로 DB에 저장해야 조회할 수 있다. 파일만 남은 경우에는 공개되지 않는다.
4. `GET /images/toons/<generationId>/01.jpg`는 DB에서 같은 뉴스툰의 컷 순서와 URL을 대조하고 디스크의 네 파일을 검사한다. 통과하면 요청한 JPEG만 반환한다. 미게시, 누락, 손상, 허용되지 않은 파일명은 404다. 로컬 시연에서는 한 장을 요청할 때도 전체 묶음을 확인한다.

## 로컬 검증

`backend/`에서 JDK 21로 실행한다. 테스트는 루프백 HTTP 서버, 임시 폴더와 H2를 사용한다. 실제 키는 필요 없다.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=Panel*Test,GenerationPolicyTest,StoryboardGeneratorTest" test
```
