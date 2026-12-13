# 뉴스툰 (NewsToon) 유스케이스 설계서 (Use Case)

* **프로젝트명:** 뉴스툰 (NewsToon)
* **연계 문서:** [NEWSTOON_기획서.md](./NEWSTOON_기획서.md) · [WBS.md](./WBS.md) · [GANTT_CHART.md](./GANTT_CHART.md)

---

## 1. 액터 (Actor) 정의

| 액터 | 유형 | 역할 및 권한 |
| :--- | :---: | :--- |
| **비회원 (Guest)** | 주 액터 | 홈 피드·카테고리 탐색, 릴스 시청, 공공누리 원문/출처 확인, AI 챗봇 질문, 회원가입·로그인 |
| **일반 회원 (User)** | 주 액터 | 비회원의 모든 기능 + **사용자 지정 캐릭터·화풍 4컷 생성**, 좋아요 토글, 북마크 저장 및 저장함 조회, 한 줄 댓글 작성·본인 댓글 삭제 |
| **관리자 (Admin)** | 주 액터 | 일반 회원의 모든 기능 + 뉴스툰 생성 배치(`NewsToonCreateJob`) 수동 실행 및 결과 확인 |
| **스케줄러 (Scheduler)** | 시스템 액터 | 정해진 주기(오전 7시 / 오후 6시)로 `NewsToonCreateJob` 자동 트리거 |
| **정책브리핑 API / Global Voices RSS** | 외부 시스템 | 국내 공공누리 제1유형 정책뉴스 본문과 Global Voices의 CC BY 적용 영문 기사 본문을 제공 |
| **Spring AI (LLM / Image)** | 외부 시스템 | 국내·해외 기사를 한국어 4컷 대화형 대본·이미지로 각색·생성하고, 문맥 기반 질문에 답변 생성 |

---

## 2. 유스케이스 다이어그램 (Use Case Diagram)

```mermaid
flowchart LR
    Guest["비회원 (Guest)"]
    User["일반 회원 (User)"]
    Admin["관리자 (Admin)"]
    Scheduler["배치 스케줄러"]
    PublicAPI[["공공데이터포털 API (국내)"]]
    GlobalVoicesRSS[["Global Voices RSS (해외·필수)"]]
    SpringAI[["Spring AI (LLM/Image)"]]

    User -->|일반화| Guest
    Admin -->|일반화| User

    subgraph System["뉴스툰 (NewsToon) 시스템"]
        UC01(["UC-01 회원가입 / 로그인"])
        UC02(["UC-02 홈 피드 및 카테고리 탐색"])
        UC03(["UC-03 릴스·4컷 만화 시청"])
        UC04(["UC-04 국내외 출처·원문 확인"])
        UC05(["UC-05 문맥 기반 AI 챗봇 질문"])
        UC06(["UC-06 좋아요 토글"])
        UC07(["UC-07 북마크 및 저장함 관리"])
        UC08(["UC-08 한 줄 댓글 조회·작성·삭제"])
        UC09(["UC-09 뉴스툰 자동 생성 배치"])
        UC10(["UC-10 관리자 수동 배치 실행"])
        UC11(["UC-11 사용자 지정 캐릭터·화풍 4컷 생성"])
        UC_AUTH(["JWT 인증·권한 확인"])
    end

    Guest --> UC01
    Guest --> UC02
    Guest --> UC03
    Guest --> UC05
    Guest --> UC08

    UC03 -.->|include| UC04
    UC02 -.->|릴스 이동| UC03

    User --> UC06
    User --> UC07
    User --> UC11

    UC06 -.->|include| UC_AUTH
    UC07 -.->|include| UC_AUTH
    UC08 -.->|작성/삭제 include| UC_AUTH
    UC11 -.->|include| UC_AUTH
    UC11 -.->|생성 결과 시청| UC03

    Admin --> UC10
    UC10 -.->|include| UC_AUTH
    UC10 -.->|include| UC09
    Scheduler --> UC09

    UC05 --> SpringAI
    UC09 --> PublicAPI
    UC09 --> GlobalVoicesRSS
    UC09 --> SpringAI
    UC11 --> SpringAI
```

---

## 3. 유스케이스 목록 요약

| ID | 유스케이스명 | 액터 | 우선순위 | 매핑 API / 라우트 |
| :--- | :--- | :--- | :---: | :--- |
| **UC-01** | 회원가입 및 로그인 (JWT) | 비회원, 회원 | M | `POST /api/auth/signup`, `POST /api/auth/login`, `GET /api/auth/me` (`/login`, `/signup`) |
| **UC-02** | 홈 피드 및 카테고리 탐색 | 비회원, 회원 | M | [목록과 선택한 기사 상세](api/README.md) (`/`) |
| **UC-03** | 릴스형 4컷 만화 시청 | 비회원, 회원 | M | `GET /api/toons`, `GET /api/toons/{toonId}` (`/reels`) |
| **UC-04** | 출처 및 원문 확인 (국내/해외) | 비회원, 회원 | M | `GET /api/toons/{toonId}` (출처 바텀 시트 — 공공누리/Global Voices·CC BY) |
| **UC-05** | 문맥 기반 AI 챗봇 질문 | 비회원, 회원, Spring AI | S | `POST /api/toons/{toonId}/chat` (AI 질문 바텀 시트) |
| **UC-06** | 좋아요 토글 | 회원 | S | `POST /api/toons/{toonId}/like` |
| **UC-07** | 북마크 및 저장함 관리 | 회원 | S | `POST /api/toons/{toonId}/bookmark`, `GET /api/users/me/bookmarks` (`/bookmarks`) |
| **UC-08** | 한 줄 댓글 조회·작성·삭제 | 비회원(조회), 회원(작성/삭제) | S | `GET/POST /api/toons/{toonId}/comments`, `DELETE /api/comments/{commentId}` |
| **UC-09** | 뉴스툰 자동 생성 배치 (국내·해외) | 스케줄러, 정책브리핑 API·Global Voices RSS, Spring AI | M | `NewsToonCreateJob` (국내·해외 필수 수집·이용 조건 확인·한국어 4컷 생성) |
| **UC-10** | 관리자 수동 배치 실행 | 관리자 | S | `POST /api/batch/run` (`ROLE_ADMIN`) |
| **UC-11** | 사용자 지정 캐릭터·화풍 4컷 생성 | 회원, Spring AI | S | `GET /api/styles`, `GET/POST /api/toons/{toonId}/variants` |

---

## 4. 주요 유스케이스 상세 명세서

### UC-01. 회원가입 및 로그인
* **액터:** 비회원
* **사전 조건:** 회원가입 시 미등록 이메일이어야 함.
* **기본 흐름 (Main Flow):**
  1. 사용자가 `/signup`에서 이메일, 닉네임, 비밀번호를 입력하고 제출한다.
  2. 시스템이 입력값 유효성 및 이메일 중복을 검증하고 비밀번호를 BCrypt로 해싱해 `users` 테이블에 저장한다.
  3. 사용자가 `/login`에서 이메일·비밀번호를 입력하면 시스템이 비밀번호를 대조하고 JWT Access Token과 사용자 정보를 반환한다.
  4. 프론트엔드가 토큰을 저장하고 Axios 인터셉터에 `Authorization: Bearer <token>` 헤더를 자동 첨부한다.
* **대안/예외 흐름:**
  * 이미 가입된 이메일이면 `409 Conflict`와 오류 메시지를 반환한다.
  * 비밀번호가 틀리거나 존재하지 않는 계정이면 `401 Unauthorized`를 반환한다.
  * 만료·변조된 토큰으로 보호 API 호출 시 `401 Unauthorized`를 반환하고 토큰을 초기화한다.
* **사후 조건:** 인증 세션(JWT)이 활성화되어 좋아요·북마크·댓글 기능이 열린다.

---

### UC-02. 홈 피드 및 카테고리 탐색 (`/`)
* **액터:** 비회원, 일반 회원
* **사전 조건:** DB에 1건 이상의 뉴스툰이 등록되어 있다.
* **기본 흐름 (Main Flow):**
  1. 홈(`/`)에서 `GET /api/toons`로 기사 카드 목록을 받아 대표 이미지(`thumbnailUrl`)를 표시한다.
  2. 네 컷 미리보기에는 선택한 기사 한 건의 `GET /api/toons/{toonId}` 상세 응답을 사용한다.
  3. 카테고리 탭(전체·국내·정책·경제·IT·사회·해외)을 선택하면 `GET /api/toons?category=...`로 목록을 필터링한다.
  4. 원하는 이슈의 `릴스 보기` 버튼을 누르면 해당 뉴스툰(`?toonId=...`)부터 시작하는 릴스 뷰어(`/reels`)로 이동한다.
* **대안/예외 흐름:**
  * 선택한 카테고리에 기사가 없으면 빈 목록 안내를 표시한다.
  * 백엔드 연결 실패 시 오류 안내 메시지를 출력한다.
* **사후 조건:** 사용자가 원하는 주제의 뉴스툰을 찾아 릴스 시청(`UC-03`)으로 진입한다.

---

### UC-03. 릴스형 4컷 만화 시청 (`/reels`)
* **액터:** 비회원, 일반 회원
* **사전 조건:** DB에 1건 이상의 뉴스툰과 컷 데이터가 존재한다.
* **기본 흐름 (Main Flow):**
  1. 사용자가 상단 **`릴스`** 메뉴를 클릭하거나 홈에서 특정 뉴스툰의 `릴스 보기`를 클릭한다.
  2. 뷰어는 `GET /api/toons`의 카드 목록으로 기사 순서를 정하고 대표 이미지를 표시한다.
  3. `GET /api/toons/{toonId}`로 활성 기사의 본편 네 컷과 자막, 출처를 받아 표지를 구성한다. 본편은 기·승·전·결을 3.5초 간격으로 한 컷씩 전환하며 Ken Burns 모션을 적용한다.
  4. 사용자는 상단 프로그레스 바 또는 좌우 화면 탭으로 슬라이드를 이동하거나 `일시정지/재생` 버튼으로 본편 자동 전환을 제어한다. 네 컷이 끝나면 한 줄 정리와 참고문헌을 표시하고 자동 전환을 멈춘다.
  5. 사용자가 위/아래로 스와이프하거나 `↑`/`↓` 키·이동 버튼을 누르면 다음/이전 뉴스툰으로 스냅 이동한다.
* **대안/예외 흐름:**
  * OS/브라우저에 `prefers-reduced-motion: reduce`가 설정되어 있으면 자동 컷 전환과 줌 모션을 비활성화하고 수동 넘김으로 동작한다.
  * 선택한 카테고리에 뉴스툰이 없으면 빈 상태 안내 메시지를 출력한다.
* **사후 조건:** 사용자는 출처 정보에서 UC-04로 이동할 수 있다. 목록·상세 조회, 미리 불러오기와 표지 표시만으로 시청 횟수를 늘리지 않는다.
* **2차 통계 연동:** 릴스 첫 컷을 표시할 때 본편 시작을, 네 컷을 모두 본 뒤 마무리에 도착할 때 도달 이벤트를 `POST /api/toons/{toonId}/view-events`로 전송한다. 같은 보기 세션과 기사에서 각 이벤트는 한 번만 집계한다.

---

### UC-04. 국내·해외 출처 및 원문 확인
* **액터:** 비회원, 일반 회원
* **사전 조건:** 사용자가 홈 목록 또는 릴스 뷰어에서 뉴스툰을 보고 있다.
* **기본 흐름 (Main Flow):**
  1. 뉴스툰 표지에 출처 번호를 표시하고 마무리 슬라이드 하단에 같은 번호로 참고문헌을 표시한다. 해외 뉴스툰의 표지 상단에는 Global Voices 작성자와 원문 링크를 표시한다.
  2. 사용자가 릴스 우측 액션 레일의 `출처` 버튼을 누르면 출처 패널(모바일 바텀 시트)이 열린다.
  3. 출처 패널에 국내는 공공누리 제1유형 안내를, 해외는 CC BY 라이선스 링크와 한국어 4컷 재구성 표시를 제공한다. 사용자는 `원문 기사 확인하기`(`source.url`)를 눌러 새 탭에서 원문을 열람한다.
* **대안/예외 흐름:**
  * 외부 원문 링크는 `rel="noopener noreferrer"`로 새 탭에서 열려 현재 릴스 시청 위치가 유지된다.
* **사후 조건:** 이용 조건에 맞는 국내외 출처와 원문 링크를 확인할 수 있다.

---

### UC-05. 문맥 기반 AI 챗봇 질문
* **액터:** 비회원, 일반 회원, Spring AI
* **사전 조건:** 사용자가 특정 뉴스툰을 시청 중이다.
* **기본 흐름 (Main Flow):**
  1. 사용자가 릴스 우측 액션 레일의 `AI 질문` 버튼을 눌러 문맥 패널(모바일 바텀 시트)을 연다.
  2. 추천 질문 버튼을 클릭하거나 궁금한 용어·지원 조건을 입력하고 전송한다(`POST /api/toons/{toonId}/chat`).
  3. 백엔드가 해당 뉴스툰의 제목, 요약, 4컷 자막을 System Prompt에 주입해 Spring AI `ChatClient`를 호출한다.
  4. 시스템이 원문 문맥 기반의 답변과 출처 기관명을 반환하고 채팅창에 표시한다.
* **대안/예외 흐름:**
  * 질문이 공백이거나 300자를 초과하면 `400 Bad Request`를 반환한다.
  * 존재하지 않는 `toonId`면 `404 Not Found`를 반환한다.
  * AI API 키가 미설정되었거나 외부 AI 호출이 실패하면 해당 뉴스툰 요약·관련 컷을 기반으로 로컬 폴백 응답(`fallback: true`)을 반환해 서비스 중단을 방지한다.
* **사후 조건:** 사용자가 릴스 피드 흐름을 끊지 않고 정책·시사 배경지식을 이해한다.

---

### UC-06 / UC-07 / UC-08. 좋아요·북마크·한 줄 댓글
* **액터:** 일반 회원 (댓글 조회는 비회원 포함)
* **사전 조건:** 유효한 JWT 토큰을 보유한 로그인 상태.
* **기본 흐름 (Main Flow):**
  1. **좋아요 (`UC-06`):** `POST /api/toons/{toonId}/like` 호출 시 `user_like` 존재 여부에 따라 추가/삭제 토글 후 최신 `liked`, `likeCount` 반환.
  2. **북마크 (`UC-07`):** `POST /api/toons/{toonId}/bookmark` 호출 시 `user_bookmark` 토글; `/bookmarks` 화면에서 `GET /api/users/me/bookmarks`로 저장 목록을 조회하고 클릭 시 해당 릴스로 이동.
  3. **댓글 (`UC-08`):** 댓글 탭에서 `GET /api/toons/{toonId}/comments`로 목록 조회, `POST`로 1~300자 댓글 등록, 본인 댓글에 한해 `DELETE /api/comments/{commentId}`로 삭제.
* **대안/예외 흐름:**
  * 비회원이 좋아요·북마크·댓글 작성을 시도하면 로그인 화면(`/login`)으로 안내한다.
  * 타인이 작성한 댓글 삭제 요청 시 `403 Forbidden`을 반환하고 데이터를 보존한다.
  * 공백 댓글 또는 300자 초과 입력 시 `400 Bad Request`를 반환한다.
* **사후 조건:** 사용자 인터랙션 데이터가 DB에 영속화되어 UI에 즉시 반영된다.

---

### UC-09 / UC-10. 뉴스툰 자동 생성 배치 및 관리자 수동 실행
* **액터:** 스케줄러, 관리자 (`ROLE_ADMIN`), 정책브리핑 API, Global Voices RSS, Spring AI
* **사전 조건:** 수동 실행(`UC-10`)의 경우 `ROLE_ADMIN` 권한 JWT 필요.
* **기본 흐름 (Main Flow):**
  1. 스케줄러 또는 관리자의 `POST /api/batch/run` 요청으로 `NewsToonCreateJob`이 실행된다.
  2. **Reader** — 국내 정책브리핑 API에서 본문과 관련 부처를 읽고, 해외 Global Voices RSS에서 `title`, `link`, `pubDate`, `dc:creator`, `content:encoded`를 읽어 본문 HTML의 텍스트를 추출한다. RSS 연결에는 별도 키가 필요 없다. [정책뉴스 API 명세](https://www.data.go.kr/data/15095335/openapi.do) · [Global Voices RSS](https://globalvoices.org/feed/)
  3. **Processor**
     * 국내는 공공누리 제1유형, 해외는 CC BY가 적용되는 자체 제작 기사인지 확인한다. 제휴 전재물이거나 가공 조건을 확인할 수 없는 기사는 건너뛰며, 원문 제3자 미디어는 처리하지 않는다.
     * 국내는 `NewsItemId`로 식별하고 `ModifyId`를 비교한다. 해외는 RSS `guid`를 쓰며 비어 있으면 원문 URL을 사용한다. 공급원과 기사 키가 같고 변경이 없으면 대상에서 제외한다.
     * 정책기사의 수정 차수가 증가하면 4컷을 다시 생성한다. 새 버전 저장이 성공하면 공개본을 갱신하고 이전 화풍 캐시를 무효화한다.
     * 신규 기사면 Spring AI `ChatClient`로 4컷 대본(JSON)을 생성한다(해외 영문 기사는 한국 독자 눈높이로 자연스럽게 의역·배경 풀이 각색). 이어 `ImageModel`로 컷 이미지를 생성해 로컬 업로드 경로(`./uploads/images/toons/`)에 저장한다.
  4. **Writer** — 원문·작성자·라이선스·원문 링크를 `article`에 보관한다. 해당 원문에 연결된 `newstoon` 한 건과 `newstoon_cut` 네 건을 MyBatis로 한 트랜잭션에서 저장한다.
  5. 실행 결과(`status`, `readCount`, `writtenCount`, `skippedCount`)를 반환한다.
* **대안/예외 흐름:**
  * 일반 회원(`ROLE_USER`)이 `POST /api/batch/run`을 호출하면 `403 Forbidden`을 반환한다.
  * 외부 AI API 일시 오류와 타임아웃은 Spring Batch의 `ChunkOrientedStep`에서 기사당 최대 두 번 재시도한다. 해당 기사의 생성이 계속 실패하면 기록하고 건너뛴다. 건너뛴 기사가 다섯 건을 넘으면 스텝을 실패로 기록한다. [Spring Batch 6.0 재시도 설정](https://docs.spring.io/spring-batch/reference/6.0/step/chunk-oriented-processing/retry-logic.html)
  * 공공 API 키 또는 AI 키가 미설정된 로컬 환경에서는 국내 정책기사와 Global Voices RSS 샘플, 규칙 기반 4컷 폴백으로 파이프라인을 안전하게 검증한다.
* **사후 조건:** 국내 공공누리 제1유형 및 해외 CC BY 뉴스툰이 DB에 적재되어 국내외 피드에 노출된다. Global Voices에서 가져온 항목은 `GLOBAL` 카테고리에서 확인할 수 있다.

---

### UC-11. 사용자 지정 캐릭터·화풍 4컷 생성
* **액터:** 일반 회원, Spring AI
* **사전 조건:** 유효한 JWT 로그인 상태이며, 대상 뉴스툰(`toonId`)이 DB에 존재한다.
* **기본 흐름 (Main Flow):**
  1. 사용자가 릴스 또는 홈 화면에서 `캐릭터 바꾸기` 버튼을 눌러 스타일 선택 패널을 연다.
  2. 기본 프리셋(`귀염 뽀짝 파스텔풍`, `2D 가족 시트콤풍`, `90년대 레트로 만화풍` 등) 중 하나를 선택하거나 원하는 캐릭터·화풍을 직접 입력한다.
  3. 프론트엔드가 `POST /api/toons/{toonId}/variants`를 호출한다.
  4. 백엔드가 프리셋 요청이면 `newstoon_variant` 캐시를 먼저 조회해, 캐시 히트 시 추가 AI 호출 없이 즉시 반환한다.
  5. 신규 생성이 필요하면 `StylePromptMapper`가 저작권 명칭을 안전한 **Style DNA**로 변환하고, `ChatClient`(캐릭터 말투 반영 대화형 4컷 JSON) + `ImageModel`(말풍선 없는 순수 4컷 이미지)으로 생성해 DB와 로컬 스토리지에 저장한다.
  6. 뷰어가 선택한 캐릭터 버전의 대화형 말풍선 4컷 만화(릴스 / 4컷 한눈에)로 즉시 전환한다.
* **대안/예외 흐름:**
  * 비회원이 생성 요청 시 로그인 화면(`/login`)으로 안내한다.
  * 직접 입력 프롬프트가 공백이거나 허용 길이를 초과하면 `400 Bad Request`를 반환한다.
  * 일일 커스텀 생성 한도를 초과하면 `429 Too Many Requests`로 안내한다.
  * AI API 키 미설정 시 선택한 캐릭터 말투와 스타일 프레임이 반영된 폴백 대화형 4컷을 반환한다.
* **사후 조건:** 생성된 캐릭터 버전이 DB에 캐싱되어 재조회 및 타 사용자 열람 시 즉시 재사용된다.
