# 뉴스툰 (NewsToon) 전체 개발 기획서

> **"읽지 말고 넘겨보세요 — 국내 정책부터 해외 외신까지, 내가 원하는 캐릭터와 4컷 만화로 보는 AI 릴스 뉴스"**
>
> 국내 정책뉴스와 Global Voices 기사를 한국어 4컷 만화로 재구성하고, 세로형 릴스 화면에서 보여주는 포트폴리오 프로젝트

* **문서 버전** v1.4 · 2026-12-15 · 로컬 포트폴리오 시연 계획 GL-ISSUE-058
* **개발 기간:** **2026-12-11 (금) ~ 2026-12-23 (수)** (총 13일 / 평일 9 영업일, 주말 버퍼)
* **기술 스택** — Java 21 · Maven Wrapper 3.9.16 · Spring Boot 4.1.3 · Spring Batch 6.0.6 · MyBatis 4.1.0 · 로컬 H2 / 선택 MySQL · Vue 3 · Vite 8 · Node.js 24 · pnpm 11. 인증은 Spring Security(JWT), AI 연동은 Spring AI 2.0.x, 화면 확장은 Vue Router·Pinia를 사용한다.
* **개별 산출물 연계:** [WBS.md](./WBS.md) · [GANTT_CHART.md](./GANTT_CHART.md) · [USE_CASE.md](./USE_CASE.md)

---

## 1. 프로젝트 개요

* **프로젝트명:** 뉴스툰 (NewsToon)
* **서비스 한 줄 소개:** 딱딱한 국내 텍스트 뉴스와 언어 장벽이 있는 해외 외신을 AI 기반의 **한국어 대화형 4컷 만화**와 **세로형 릴스(Reels)** 로 재구성하고, **사용자가 원하는 캐릭터·화풍으로 직관적으로 이해**할 수 있게 돕는 웹 서비스
* **주요 타겟층:**
  * 텍스트 뉴스는 멀리하지만 릴스·쇼츠·웹툰은 매일 소비하는 **2030 세대**
  * 긴 기사나 전문 용어 때문에 뉴스 접근에 피로감을 느끼는 **시니어 및 시사 입문자**
  * 출퇴근 시간에 국내 정책·경제 이슈는 물론 **영어 원문 부담 없이 해외 지역사회·사회·문화 이슈**까지 빠르게 파악하고 싶은 **직장인·취업준비생**

### 1.1. 아이디어 구체화 (5가지 핵심 질문)

| 질문 | 뉴스툰(NewsToon) 정의 |
| :--- | :--- |
| **누구를 위한?** | 텍스트 위주 기사에 피로감을 느끼지만 숏폼(릴스/쇼츠)과 웹툰은 매일 소비하는 2030 세대·취준생·직장인 |
| **무엇을?** | 국내 주요 정책뉴스와 **해외 글로벌 외신(영문 기사)** 을 **한국어 대화형 말풍선이 담긴 4컷 만화**로 재구성해 **릴스(세로 스와이프)** 또는 **4컷 한눈에 보기**로 소비하고, **원하는 캐릭터·화풍으로 커스텀**할 수 있는 AI 뉴스 플랫폼 |
| **어떻게?** | 평소에는 로컬에 등록한 국내외 뉴스툰을 Vue 피드에서 읽는다. 발표 때는 관리자가 Spring Batch를 한 번 실행해 정책브리핑 또는 Global Voices에서 새 기사를 수집하고 GMS로 4컷이 게시되는 과정을 보여준다. |
| **왜 필요한가?** | 기존 뉴스 앱은 텍스트 피로도가 높고, 해외 IT·경제 외신은 영어 번역·배경지식 장벽까지 겹쳐 젊은 층의 뉴스 회피 현상이 심화되고 있으며 수동 제작으로는 속보성과 취향을 따라가기 어려움 |
| **차별점?** | ① 단순 요약이 아닌 **대화형 말풍선 4컷 만화 + 릴스 UX**<br>② **해외 외신 그림 이해(Global 4-Cut):** Global Voices 영문 기사를 번역 피로 없이 한국어 4컷 만화·시각 장면으로 직관적 이해<br>③ **사용자 지정 캐릭터·화풍 커스텀**(귀여운 파스텔 동물풍, 미국 2D 시트콤풍, 한국 웹툰풍, 직접 입력)으로 개인화된 뉴스 경험 제공<br>④ **사전 제작 피드 + 관리자 요청형 Spring Batch**로 응답 지연과 AI API 비용 통제<br>⑤ **공공누리 제1유형과 CC BY** 이용 조건을 확인하는 수집 과정 및 **문맥 기반 AI Q&A 챗봇** 결합 |

### 1.2. 로컬 시연 운영안

서버는 개발과 발표에 필요한 동안만 실행한다. 발표를 시작할 때는 이미 검수한 국내외 뉴스툰이 피드에 보인다. 발표자는 관리자 화면에서 새 기사 한 건을 요청하고, 처리되는 동안 릴스·저장함·기사별 질문을 보여준 뒤 실행 결과와 새 공개본을 확인한다.

| 상황 | 입력과 처리 | 결과 |
| --- | --- | --- |
| 사전 제작 자료 등록 | 정책브리핑·Global Voices의 이용 가능한 기사와 대본을 로컬에 준비한다. 6.3 Astra로 미리 제작한 무자막 본편 4장을 기사에 연결한다. | `PREGENERATED`로 등록한다. 국내외 각 1건부터 확인한 뒤 총 20~30건을 목표로 한다. |
| 개발·CI | 기본 모드 `MOCK`에서 고정 기사와 로컬 응답으로 배치 단계를 재현한다. | 격리된 테스트 저장소에서만 결과를 확인한다. 공개 피드·실제 사용량·시청 통계에 넣지 않는다. |
| 실제 생성 시연 | 서버 설정과 관리자 요청이 모두 허용할 때만 `GMS`로 실행한다. 선택한 공급원에서 적격 기사 최대 1건을 처리한다. | 대본·네 컷을 검증한 뒤 `GMS`로 게시한다. 실제 실행 ID와 호출 내역을 추적한다. |
| 선택 확장 | 로컬 모델을 별도로 연동하면 `LOCAL`로 생성한다. | 미구현 환경에서는 사용 불가로 안내한다. 사전 제작 자료를 읽는 데 로컬 모델 설치는 필요 없다. |

**구현 순서**는 다음과 같다. 이 문서는 계획이며 실제 연동 성공 여부는 통합 검증 이슈 (GL-ISSUE-036)에 기록한다.

1. GL-ISSUE-059에서 실행 모드와 외부 호출 허용 조건을 확정한다. GL-ISSUE-060의 등록 규격과 GL-ISSUE-061의 기사·그림 준비는 함께 진행한다.
2. GL-ISSUE-008의 컷 검증을 등록과 GL-ISSUE-009 배치에서 공유한다. GL-ISSUE-010의 피드 계약을 유지하고 GL-ISSUE-054·GL-ISSUE-055에서 실제 호출 기록과 실행 한도를 연결한다.
3. GL-ISSUE-016·GL-ISSUE-017·GL-ISSUE-020의 관리자 실행과 상태 조회를 연결한다. 1차 프론트·백엔드 통합 검증 후 이용 통계와 GL-ISSUE-056·GL-ISSUE-057 비용 조회를 진행한다.

---

## 2. 기획 배경 및 문제 정의

1. **텍스트 뉴스의 높은 진입장벽:** 기사 본문이 길고 행정·경제 용어가 딱딱해 모바일 환경에서 끝까지 읽는 비율이 낮음.
2. **숏폼·시각 중심 소비 패턴:** 인스타그램 릴스, 유튜브 쇼츠, 웹툰 등 직관적·시각적 콘텐츠 소비가 일상화됨.
3. **기존 AI 뉴스 요약의 한계와 획일성:** 단순 3줄 요약은 흥미를 끌기 어렵고, 고정된 화풍의 콘텐츠는 사용자 취향에 따른 몰입감을 주기 어려움.
4. **해외 뉴스의 언어·배경지식 장벽** — 해외 지역사회와 사회·문화 이슈는 원문으로 읽을 때 현지 배경과 용어를 함께 알아야 하므로, 한국어 만화로 맥락을 풀어주는 경험이 필요함.
5. **저작권·약관 및 AI 기술 제약:**
   * 포털 뉴스 API의 AI 입력·가공 금지 약관(2026년 9월 개정)으로 합법적 데이터 파이프라인 설계가 필수.
   * 이미지 생성 AI에 한글 대사를 직접 그리게 하면 글자가 깨지고, 저작권 캐릭터명을 그대로 넣으면 안전 필터에 차단되는 문제를 아키텍처 수준에서 해결해야 함.

---

## 3. 핵심 기능 및 차별화 설계

### 3.1. 전용 릴스 뷰어(`/reels`) & 4컷 대화형 만화 뷰어
* **전용 릴스 메뉴:** 상단 내비게이션(`홈` · **`릴스`** · `저장함` · `로그인`)에 릴스 전용 진입점을 배치해 언제든 세로 스와이프(`scroll-snap-type: y mandatory`)로 연속 시청.
* **하이브리드 대화형 말풍선 렌더링:**
  * AI 이미지 안에 한글을 직접 그릴 때 발생하는 글자 깨짐을 방지하기 위해, 백엔드 `ChatClient`(JSON Structured Output)가 컷별 `화자(speaker)`, `대사(dialogue)`, `말풍선 유형(speech/thought/narration)`, `배치 위치`를 구조화해 생성.
  * 이미지는 말풍선 없는 순수 만화 컷으로 생성하고, 프론트엔드(Vue 3)가 **만화 컷 테두리 + 꼬리 달린 말풍선·나레이션 박스**를 선명하게 오버레이 렌더링.
* **뷰어 모드 전환:** 릴스는 **표지 → 기·승·전·결 한 컷씩 → 마무리와 참고문헌** 순서로 보여준다. 본편에 3.5초 자동 전환과 Ken Burns 모션을 적용하고 마무리에서 정지한다. 상단 토글로 **4컷 한눈에(2×2 만화판)** 로 전환할 수 있다.

### 3.2. 사용자 지정 캐릭터·화풍 커스텀 뉴스툰 (핵심 추가 기능)
* **생성 규격** — 기사 근거와 지정 캐릭터로 기승전결 대본을 만든 뒤, 컷마다 세로 이미지 한 장을 생성한다. [4컷 생성 규격](comic-generation/README.md)
* **이용 방식**은 준비된 캐릭터·화풍 조합을 골라 4컷을 전환하는 것이다. 직접 입력한 설정으로 새 그림을 만드는 기능은 로컬 모델 연동 시 선택적으로 제공한다.
* **기본 제공 프리셋 & 저작권 안전 변환(Style DNA):**
  * OpenAI 등 이미지 모델에 실제 저작권·상표 캐릭터명(`Chiikawa`, `Simpsons` 등)을 그대로 넣으면 정책 필터에 차단되므로, 백엔드 `StylePromptMapper`가 **화풍·외형 특징 묘사(Style DNA)** 로 자동 안전 변환해 전달.

| 스타일 키 (`style_key`) | 사용자 표시명 | 캐릭터 말투 톤 | 이미지 생성 Style DNA (안전 변환 프롬프트) |
| :--- | :--- | :--- | :--- |
| `EDITORIAL` *(기본)* | 뉴스툰 오리지널 | 친절하고 명료한 앵커 톤 | Clean Korean editorial webtoon, crisp ink outlines, warm muted gouache palette |
| `PASTEL_CUTE` | 귀염 뽀짝 파스텔풍 *(치이카와 느낌)* | 순수하고 다정한 감탄형 말투 | Adorable round chubby plush-like tiny animal characters, soft hand-drawn crayon lines, pastel watercolor |
| `SITCOM_2D` | 2D 가족 시트콤풍 *(심슨 느낌)* | 위트 있고 직설적인 풍자 대화체 | Bold black ink outlines, flat vibrant cel-shaded 2D American sitcom cartoon style, lively expressions |
| `RETRO_COMIC` | 90년대 레트로 만화풍 | 정겹고 유쾌한 신문 4컷 만화체 | Classic 1990s Korean newspaper 4-panel comic strip, warm halftone texture, expressive ink strokes |
| `CUSTOM` | 사용자 직접 입력 | 입력한 캐릭터 역할 반영 | 사용자가 입력한 캐릭터·화풍 키워드(예: "안경 쓴 고양이 기자")를 안전 필터 검증 후 스타일 프리픽스와 합성 |

* **캐릭터 버전과 호출 제한**
  * 기사 ID·수정 차수, 캐릭터 설정, 화풍, 프롬프트 버전이 모두 일치하는 완성본을 재사용한다.
  * 로컬 시연에서는 준비된 버전을 우선 제공한다. 직접 입력은 로컬 처리기와 개인별 횟수 제한을 적용할 수 있을 때만 생성한다. 캐시가 없어도 사용자 요청으로 GMS를 호출하지 않는다.

### 3.3. Global Voices 해외 기사와 AI 챗봇
* **외국 뉴스를 그림으로 직관 이해 (`GLOBAL` 해외 카테고리):**
  * **필수 해외 수집** — [Global Voices 공개 RSS](https://globalvoices.org/feed/)에서 별도 API 키 없이 영문 기사를 수집한다. `title`, `link`, `pubDate`, `dc:creator`, `content:encoded`를 읽어 제목·원문 URL·발행일·작성자·본문으로 매핑한다.
  * 대본은 영어 근거와 한국어 기승전결을 연결한다. 사전 제작본과 실제 배치 결과에 같은 검증 기준을 적용한다.
  * 사용자는 영어 기사를 읽지 않고도 **4컷 만화 릴스만으로 글로벌 이슈의 맥락을 한눈에 파악**할 수 있으며, 출처 패널에서 **Global Voices 영문 원문 링크**로 바로 이동하거나 AI 챗봇에게 *"이 기사에서 나온 해외 용어나 배경이 뭐야?"* 라고 바로 질문 가능.
  * **캐릭터 커스텀과의 시너지:** Global Voices의 해외 기사를 `2D 가족 시트콤풍`이나 `귀염 뽀짝 파스텔풍` 등 원하는 캐릭터 버전으로 바꿔 감상하는 차별화된 UX 제공.
* **기사별 RAG 질문**은 현재 기사와 연결한 추가 자료에서 문단을 검색하고 근거 링크를 표시한다. 시연에는 준비된 색인과 로컬 응답을 사용한다. 예시 응답과 근거 부족을 화면에서 구분한다.
* **출처·이용 조건** — 국내는 공공누리 제1유형 기사를 기관명·원문 링크와 함께 표시한다. 해외는 [Global Voices 이용 가이드](https://globalvoices.org/about/global-voices-attribution-policy/)에 따라 CC BY가 적용되는 자체 제작 기사만 처리한다. 해외 뉴스툰 상단에 작성자와 원문 링크를 두고, 매체명·라이선스 링크·한국어 4컷 재구성 여부를 표시한다. 제휴 전재물, 가공 조건을 확인하기 어려운 글, 원문에 포함된 제3자 이미지·영상은 4컷 생성에 사용하지 않는다. 정기 게재 시에는 Global Voices의 편집부 연락 안내를 따른다.

---

## 4. 시스템 아키텍처 및 기술 스택

### 4.1. 시스템 아키텍처 다이어그램

```mermaid
flowchart TB
    subgraph Client["Front-End (Vue 3 · Vite · Pinia · Axios)"]
        UI_Home["홈 피드 / 카테고리 필터"]
        UI_Reels["전용 릴스 뷰어 (/reels) & 4컷 만화판"]
        UI_Custom["캐릭터·화풍 커스텀 선택 UI"]
        UI_Sheet["바텀 시트 (댓글 · AI 챗봇 · 기사 출처)"]
        UI_Admin["관리자 실행 및 단계별 현황"]
    end

    subgraph Server["Back-End (STS · Java 21 · Maven · Spring Boot 4.1.3)"]
        SEC["Spring Security + JWT Filter"]
        API_Toon["NewsToon / Interaction / Comment Controller"]
        API_Style["Character Style & Remix Controller"]
        API_Chat["Context AI Chat Controller"]
        BATCH["Spring Batch · NewsToonCreateJob"]
        IMPORT["로컬 사전 제작 자료 등록"]
        VALIDATE["기사·대본·이미지 검증 및 공개"]
        MOCK["격리된 모의 수집·생성·저장"]
        MAPPER["사전 제작 버전과 로컬 캐시"]
        DB_Layer["MyBatis Mapper"]
    end

    subgraph Storage["Database & Static Storage"]
        DB[("MySQL 8 / H2 (로컬)")]
        FS["로컬 이미지 스토리지 (uploads/images/toons)"]
    end

    subgraph External["외부 데이터 원천 및 AI"]
        PUB[["공공데이터포털 API (국내·공공누리 1유형)"]]
        GV_RSS[["Global Voices RSS (해외·필수)"]]
        AI_LLM[["GMS 대본 1회"]]
        AI_IMG[["GMS 본편 이미지 최대 4장"]]
    end

    Client -->|REST API / JWT| SEC
    SEC --> API_Toon
    SEC --> API_Style
    SEC --> API_Chat
    SEC -->|관리자 수동 실행| BATCH
    Files["로컬 기사·대본·Astra 본편 4장"] --> IMPORT
    IMPORT --> VALIDATE

    API_Toon --> DB_Layer
    API_Style --> MAPPER
    MAPPER --> DB_Layer

    API_Chat --> DB_Layer
    API_Chat --> LOCAL["기사별 로컬 검색과 응답"]

    BATCH -->|MOCK| MOCK
    BATCH -->|국내 선택| PUB
    BATCH -->|해외 선택| GV_RSS
    BATCH -->|GMS 허용 및 적격 1건| AI_LLM
    AI_LLM --> AI_IMG
    AI_IMG --> VALIDATE
    VALIDATE --> FS
    VALIDATE --> DB_Layer

    DB_Layer --> DB
```

### 4.2. 뉴스 데이터 원천 비교 및 선정 전략

| API / 소스 | 비용 및 한도 | 본문 제공 여부 | AI 가공·DB 저장 가능 여부 | 선정 결과 |
| :--- | :--- | :--- | :--- | :---: |
| **정책브리핑 정책뉴스 API** | 무료 · 공공데이터포털 인증키 필요 | **기사 본문과 관련 부처 정보** | **공공누리 제1유형이 확인된 기사**를 대상으로 출처를 보관한 뒤 가공 | **국내 필수 채택** |
| **Global Voices RSS** *(해외)* | 무료 공개 RSS · 별도 키 없이 조회 | **영문 기사 본문** (`content:encoded`) | **CC BY가 적용되는 자체 제작 기사**를 대상으로 이용 조건과 출처를 보관한 뒤 가공 | **해외(GLOBAL) 필수 채택** |
| **네이버 뉴스 검색 API** | 무료 호출 한도 제공 | 기사 요약 일부 | 검색 결과 가공과 AI 입력 제한. [약관 개정 공지](https://developers.naver.com/notice/article/33400) | **제외** |
| **NewsAPI.org** | 무료 개발 플랜 | 기사 일부 | 무료 플랜은 개발·시험 용도. [플랜 안내](https://newsapi.org/pricing) | **제외** |

문화체육관광부가 운영하는 정책브리핑 API에서 정부 정책뉴스의 본문과 관련 부처를 가져온다. 수집 범위는 정책브리핑에 등록된 정책뉴스이며, 부처별 보도자료는 별도 데이터다. [정책뉴스 API 명세](https://www.data.go.kr/data/15095335/openapi.do) · [공공누리 제1유형](https://www.kogl.or.kr/info/licenseType1.do)

* **수집 식별과 정정 처리** — 정책브리핑은 `NewsItemId`와 `ModifyId`, Global Voices는 RSS `guid`를 사용한다. 해외 `guid`가 비어 있으면 원문 URL을 식별자로 사용한다. 같은 원문의 변경 없는 재수집은 건너뛰고, 정책기사 수정 차수가 올라가면 새 대본과 컷을 만든 뒤 기존 공개본을 갱신한다. 갱신 성공 시 기존 화풍 캐시도 무효화한다.

### 4.3. 등록과 실행의 경계

- **공개 기준**은 [4컷 생성 규격](comic-generation/README.md)으로 통일한다. 원문·이용 조건·근거·대본과 1080×1920 JPEG 네 장을 검증한다. 파일 저장을 마친 뒤 공개 참조를 한 번에 전환한다. 실패하면 새 임시 파일만 정리하고 기존 공개본과 캐시를 보존한다.
- **실행 한도**는 적격 기사 최대 1건, 대본 1회, 컷별 1장씩 최대 4회다. 표지와 마무리·참고문헌은 Vue가 조립한다. 상한을 서버에서 적용하고 기동 시 Job 자동 실행과 정기 스케줄은 기본 해제한다. 승인된 호출 예산, 키, 모델과 주소가 준비되지 않으면 실제 전송을 막는다.
- **비용**은 전송한 시도별로 남긴다. 사전 등록과 모의 실행은 GMS 비용에 포함하지 않는다. 사용량·단가가 없으면 미확인으로 남기고 장수를 크레딧으로 환산하지 않는다. 금액 상한을 적용할 때는 잔액이나 최대 차감액을 알 수 없는 호출을 차단한다. 프로젝트 일일 예약·정산은 보류한다.
- **실패와 재실행**은 실행 ID로 추적한다. 자동 유료 재시도와 다른 공급자·시드로의 대체를 금지한다. 전송 여부가 불명확하면 먼저 확인하고, 관리자가 명시적으로 재실행할 때 성공한 컷을 재사용한다.

---

## 5. MoSCoW 우선순위 분류 (개발 범위 확정)

| 우선순위 | 기준 | 뉴스툰(NewsToon) 해당 기능 |
| :---: | :--- | :--- |
| **M**<br>*(Must Have)* | 서비스 성립 필수 (MVP 핵심) | • **회원 인증/인가:** 회원가입, 로그인, JWT 보안 처리 (Spring Security)<br>• **콘텐츠 공급**은 사전 제작 등록과 관리자 수동 배치로 구성한다. 국내 정책브리핑·해외 Global Voices 수집, 공통 공개 검증, MOCK과 GMS 경로를 갖춘다.<br>• **전용 릴스 뷰어(`/reels`) & 홈 피드:** 세로 스와이프, 컷 자동 전환 Ken Burns 모션, 대화형 말풍선/자막 출력<br>• **카테고리 조회와 국내외 출처:** 정책/경제/IT/사회/해외(`GLOBAL`) 필터 및 국내외 출처·원문 링크 필수 노출 |
| **S**<br>*(Should Have)* | 핵심 차별화·완성도 기능 | • **사용자 지정 캐릭터·화풍 커스텀:** 프리셋(파스텔 동물풍, 2D 시트콤풍, 레트로 등) 및 로컬 생성 가능 시 직접 입력 캐릭터로 4컷 만화 생성·캐싱 + **4컷 한눈에 보기(2×2)** 전환<br>• **사용자 인터랙션:** 좋아요 토글, 북마크(저장함), 한 줄 댓글 작성/삭제<br>• **문맥 기반 AI 챗봇:** 현재 국내·해외 뉴스툰 기반 용어·배경 Q&A (바텀 시트, 로컬 근거 검색 포함) |
| **C**<br>*(Could Have)* | 여유 시 추가 | • **사용자 기본 선호 캐릭터 저장:** 마이페이지에서 선호 화풍 기본값 설정<br>• **맞춤형 추천 피드:** 좋아요·카테고리 이력 기반 정렬<br>• **공유 기능:** 뉴스툰 링크 복사 및 4컷 이미지 저장 |
| **W**<br>*(Won't Have)* | 이번 범위 제외 | • TTS 음성 합성·오디오 재생<br>• FFmpeg 기반 MP4 동영상 렌더링<br>• 외부 SNS(인스타그램/유튜브) 자동 업로드 API 연동<br>• 사용자 직접 만화 드로잉·편집 툴 |

**MVP 검증 기준** — 국내외 사전 제작본을 각각 등록한 뒤 키 없이 처음부터 마무리·출처까지 재생한다. MOCK에서 두 공급원을 각각 실행해 중복, 정정, 전재물 제외와 실패 시 기존 공개본 보존을 검증한다. 승인된 실제 GMS 실행은 수집부터 새 공개본 확인까지 별도 기록한다. 미실행·적격 없음·실패는 실호출 성공으로 집계하지 않는다.

---

## 6. 데이터베이스 설계 (ERD)

### 6.1. ERD 다이어그램

아래는 전체 설계다. [로컬 H2 스키마](../backend/src/main/resources/db/schema-h2.sql)에는 현재 원문, 기본 뉴스툰, 기본 네 컷, 회원만 포함한다. 생성 출처·실행 연결, 화풍별 버전과 컷의 `variant_id`, 사용자 활동 테이블은 후속 작업에서 추가한다.

```mermaid
erDiagram
    article ||--o| newstoon : "원문 재구성"
    users ||--o{ user_like : "좋아요"
    users ||--o{ user_bookmark : "북마크"
    users ||--o{ toon_comment : "작성"
    users ||--o{ newstoon_variant : "커스텀 생성"
    newstoon ||--o{ newstoon_cut : "기본 4컷 보유"
    newstoon ||--o{ newstoon_variant : "캐릭터 버전 보유"
    newstoon ||--o{ user_like : "대상"
    newstoon ||--o{ user_bookmark : "대상"
    newstoon ||--o{ toon_comment : "대상"
    character_style ||--o{ newstoon_variant : "화풍 적용"
    newstoon_variant ||--o{ newstoon_cut : "커스텀 4컷 보유"

    users {
        BIGINT user_id PK
        VARCHAR email UK
        VARCHAR password_hash
        VARCHAR nickname
        VARCHAR role
        VARCHAR preferred_style_key
        TIMESTAMP created_at
    }
    article {
        BIGINT article_id PK
        VARCHAR source_provider
        VARCHAR source_article_key
        VARCHAR source_revision
        VARCHAR source_lang
        VARCHAR title
        TEXT body
        VARCHAR publisher
        VARCHAR author
        DATE published_date
        VARCHAR source_url
        VARCHAR license_code
        VARCHAR license_url
        TIMESTAMP created_at
    }
    newstoon {
        BIGINT toon_id PK
        BIGINT article_id FK,UK
        VARCHAR title
        VARCHAR summary
        VARCHAR category
        VARCHAR adaptation
        VARCHAR generation_source
        BIGINT batch_execution_id
        BIGINT view_count
        TIMESTAMP created_at
    }
    character_style {
        VARCHAR style_key PK
        VARCHAR display_name
        VARCHAR tone_guide
        TEXT style_dna_prompt
        BOOLEAN is_preset
    }
    newstoon_variant {
        BIGINT variant_id PK
        BIGINT toon_id FK
        VARCHAR style_key FK
        BIGINT created_by FK
        VARCHAR custom_prompt
        TIMESTAMP created_at
    }
    newstoon_cut {
        BIGINT cut_id PK
        BIGINT toon_id FK
        BIGINT variant_id FK
        INT cut_order
        VARCHAR image_url
        VARCHAR alt_text
        VARCHAR speaker_name
        VARCHAR bubble_type
        VARCHAR caption_text
        VARCHAR note
    }
    user_like {
        BIGINT like_id PK
        BIGINT user_id FK
        BIGINT toon_id FK
        TIMESTAMP created_at
    }
    user_bookmark {
        BIGINT bookmark_id PK
        BIGINT user_id FK
        BIGINT toon_id FK
        TIMESTAMP created_at
    }
    toon_comment {
        BIGINT comment_id PK
        BIGINT user_id FK
        BIGINT toon_id FK
        VARCHAR content
        TIMESTAMP created_at
    }
```

### 6.2. 핵심 테이블 설명
| 테이블명 | 설명 |
| :--- | :--- |
| **`users`** | 회원 계정, BCrypt 비밀번호, 권한(`USER`/`ADMIN`), 기본 선호 캐릭터 스타일 키(`preferred_style_key`) |
| **`article`** | 원문 제목·본문·언어·발행일, 발행처와 저자, 원문 및 이용 조건 링크를 저장한다. 공급원과 기사 키(`source_provider`, `source_article_key`)의 조합은 고유하며 정정 여부는 `source_revision`으로 확인한다. |
| **`newstoon`** | 원문 한 건당 기본 뉴스툰은 최대 한 건이다. 한국어 제목, 요약, 카테고리(`POLICY`/`ECONOMY`/`IT`/`SOCIETY`/`GLOBAL`), 재구성 안내, 조회수와 생성 출처(`PREGENERATED`, `GMS`, 선택적 `LOCAL`)를 저장한다. 배치로 게시했을 때만 실행 ID를 연결한다. 기사 공급원은 `article`에 별도로 보관한다. |
| **`character_style`** | 기본 제공 캐릭터·화풍 프리셋 목록 및 저작권 안전 변환용 `style_dna_prompt`, 말투 가이드 |
| **`newstoon_variant`** | 특정 뉴스툰에 사용자 지정 캐릭터·화풍을 적용해 생성·캐싱된 버전 정보 (정정 차수·캐릭터·화풍·프롬프트 버전 포함) |
| **`newstoon_cut`** | 컷 순서(1~4), 로컬 이미지 키과 대체 텍스트, 화자와 말풍선 타입, 대사·자막과 주석을 저장한다. 첫 컷이 대표 이미지이며 기승전결은 컷 순서로 정한다. |
| **`user_like` / `user_bookmark` / `toon_comment`** | 사용자 인터랙션(복합 유니크 키로 중복 좋아요·북마크 방지) 및 300자 한 줄 댓글 |

---

## 7. REST API 명세 요약

| 영역 | 메서드 및 경로 | 인증 | 설명 |
| :--- | :--- | :---: | :--- |
| 인증 | `POST /api/auth/signup`, `POST /api/auth/login`, `GET /api/auth/me` | 선택/필요 | 회원가입, JWT 발급, 내 정보 조회 |
| 피드 목록 | `GET /api/toons?category=ALL&page=0&size=20` | 불필요 | [피드 계약](api/README.md)에 따라 카테고리별 카드와 대표 이미지, 출처, 페이지 정보를 반환한다. |
| 뉴스툰 상세 | `GET /api/toons/{toonId}` | 불필요 | 카드에 본편 네 컷과 자막을 더한다. 목록·상세 조회와 미리 불러오기는 시청 횟수에 반영하지 않는다. |
| 시청 기록 (2차 통계) | `POST /api/toons/{toonId}/view-events` | 선택 | 본편 시작과 마무리 도달을 별도 이벤트로 기록한다. 같은 보기 세션과 뉴스툰에서 같은 이벤트는 한 번만 집계한다. |
| **캐릭터 커스텀** | `GET /api/styles` | 불필요 | 기본 캐릭터·화풍 프리셋 목록 조회 |
| **캐릭터 커스텀** | `GET /api/toons/{toonId}/variants?styleKey=` | 선택 | 특정 뉴스툰의 캐릭터 버전 4컷 조회(캐시 히트 시 즉시 반환) |
| **캐릭터 커스텀** | `POST /api/toons/{toonId}/variants` | 필요 | `{ styleKey, customPrompt }`로 대화형 말풍선 4컷 만화 생성(준비된 버전 또는 허용된 로컬 생성) |
| 인터랙션 | `POST /api/toons/{toonId}/like`, `POST /api/toons/{toonId}/bookmark` | 필요 | [좋아요·북마크 토글과 최신 좋아요 수](api/reactions.md) |
| 인터랙션 | `GET /api/toons/{toonId}/reactions`, `GET /api/users/me/bookmarks` | 필요 | 내 좋아요·북마크 상태 조회와 최근 저장 순 목록 |
| 댓글 | `GET/POST /api/toons/{toonId}/comments`, `DELETE /api/comments/{commentId}` | 조회 불필요 / 작성·삭제 필요 | [댓글 조회, 등록(1~300자), 본인 댓글 삭제](api/comments.md) |
| AI 챗봇 | `POST /api/toons/{toonId}/chat` | 선택 | 기사별 근거 검색과 인용, 예시 응답 구분 |
| 배치 | `POST /api/batch/run` | 필요 (`ADMIN`) | 공급원과 모드 선택 후 `202 Accepted`와 실행 ID 반환. 동일 작업의 동시 시작은 차단한다. |
| 배치 관리 | 실행 목록·상세 및 재실행 (#16·#17) | 필요 (`ADMIN`) | 모드, 수집 결과, 단계별 상태와 완료 컷 수, 차단·실패 사유, 게시 여부를 실행 ID로 확인한다. |

---

## 8. 유스케이스 (Use Case)

> 개별 문서: [USE_CASE.md](./USE_CASE.md)

### 8.1. 액터 (Actor) 정의
| 액터 | 유형 | 역할 및 권한 |
| :--- | :---: | :--- |
| **비회원 (Guest)** | 주 액터 | 홈 피드·카테고리 탐색, 릴스·4컷 시청, 공공누리 출처 확인, AI 챗봇 질문, 댓글 조회, 회원가입·로그인 |
| **일반 회원 (User)** | 주 액터 | 비회원 기능 + **사용자 지정 캐릭터·화풍 4컷 생성**, 좋아요, 북마크/저장함, 댓글 작성·본인 삭제 |
| **관리자 (Admin)** | 주 액터 | 생성 모드·공급원 선택, 실행·상태 확인, 실패 후 재실행, 회원·공지 관리 |
| **자료 준비 담당자** | 주 액터 | 검수한 기사·대본·이미지를 로컬에서 등록하고 결과를 확인한다. |
| **정책브리핑 API / Global Voices RSS / GMS** | 외부 시스템 | 승인된 관리자 실행에서 선택한 공급원의 기사와 4컷 생성 결과를 제공한다. |

### 8.2. 유스케이스 다이어그램

```mermaid
flowchart LR
    Guest["비회원 (Guest)"]
    User["일반 회원 (User)"]
    Admin["관리자 (Admin)"]
    Editor["자료 준비 담당자"]
    PublicAPI[["공공데이터포털 API (국내)"]]
    GlobalVoicesRSS[["Global Voices RSS (해외·필수)"]]
    SpringAI[["GMS 대본·이미지"]]
    Local["로컬 검색·사전 제작 버전"]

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
        UC09(["UC-09 국내외 뉴스툰 생성 배치"])
        UC10(["UC-10 관리자 수동 배치 실행"])
        UC11(["UC-11 사용자 지정 캐릭터·화풍 4컷 생성"])
        UC12(["UC-12 사전 제작 자료 등록"])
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
    Editor --> UC12
    UC12 -.->|검증 후 공개| UC02

    UC05 --> Local
    UC09 --> PublicAPI
    UC09 --> GlobalVoicesRSS
    UC09 -->|실행 허용 시| SpringAI
    UC11 --> Local
```

### 8.3. 유스케이스 목록 및 핵심 상세 명세

| ID | 유스케이스명 | 액터 | 우선순위 | 핵심 흐름 요약 |
| :--- | :--- | :--- | :---: | :--- |
| **UC-01** | 회원가입 및 로그인 | 비회원 | M | 이메일 중복 검증·BCrypt 암호화 가입 → JWT 발급 및 Axios 헤더 자동 주입 |
| **UC-02** | 홈 피드 및 카테고리 탐색 | 비회원, 회원 | M | 대표 이미지로 목록 표시, 전체·국내·정책·경제·IT·사회·해외 필터링, 선택한 기사의 상세로 네 컷 미리보기 |
| **UC-03** | 릴스·4컷 만화 시청 | 비회원, 회원 | M | 상세 응답으로 표지 → 본편 네 컷(3.5초 간격) → 마무리와 출처를 구성하고 본편만 2×2 보기로 전환 |
| **UC-04** | 출처 및 원문 확인 (국내/해외) | 비회원, 회원 | M | 국내 공공누리 제1유형과 해외 CC BY 출처 표시. 해외에는 작성자·라이선스·한국어 4컷 재구성 여부 표시 |
| **UC-05** | 기사별 질문 | 비회원, 회원 | S | 관련 문단 검색과 출처 표시, 예시 응답 구분 |
| **UC-06** | 좋아요 토글 | 회원 | S | `user_like` 토글 및 최신 좋아요 수 즉시 반영 |
| **UC-07** | 북마크 및 저장함 관리 | 회원 | S | `user_bookmark` 토글 + `/bookmarks` 저장함 목록 조회·재시청 |
| **UC-08** | 한 줄 댓글 조회·작성·삭제 | 비회원(조회), 회원 | S | 댓글 목록 조회, 1~300자 등록, 본인 댓글만 삭제(타인 삭제 시 `403`) |
| **UC-09** | 국내외 뉴스툰 생성 배치 | 관리자, 선택한 공급원, GMS 또는 MOCK | M | 이용 조건·중복 확인 → 최대 1건 처리 → 4컷 검증 → 실제 생성본만 공개 |
| **UC-10** | 관리자 수동 배치 실행 | 관리자 | M | `POST /api/batch/run`으로 실행 ID를 받은 뒤 단계·완료 컷 수·게시 상태 확인 |
| **UC-11** | 캐릭터·화풍 버전 선택 | 회원 | S | 준비된 버전 전환 또는 선택적 로컬 생성 |
| **UC-12** | 사전 제작 자료 등록 | 자료 준비 담당자 | M | 국내외 기사와 대본·네 컷을 검증해 중복 없이 로컬 피드에 게시 |

#### UC-11 상세 명세 — 사용자 지정 캐릭터·화풍 4컷 생성
* **액터**는 일반 회원이다.
* **사전 조건:** 유효한 JWT 로그인 상태이며, 대상 뉴스툰(`toonId`)이 DB에 존재한다.
* **기본 흐름 (Main Flow):**
  1. 사용자가 릴스 또는 홈 화면에서 **`캐릭터 바꾸기`** 버튼을 눌러 스타일 선택 패널을 연다.
  2. 기본 프리셋(`귀염 뽀짝 파스텔풍`, `2D 가족 시트콤풍`, `90년대 레트로 만화풍` 등) 중 하나를 선택하거나, 원하는 캐릭터·화풍 설명을 직접 입력한다.
  3. 프론트엔드가 `POST /api/toons/{toonId}/variants`를 호출한다.
  4. 기사·수정 차수, 캐릭터 설정, 화풍과 프롬프트 버전이 일치하는 완성본을 찾는다.
  5. 캐시에 없으면 설정된 로컬 처리기와 개인 한도를 확인해 새 버전을 생성한다. 사용자 요청은 관리자 GMS 배치를 실행할 수 없다.
  6. 네 컷이 완성된 경우에만 뷰어가 새 버전으로 전환한다.
* **대안/예외 흐름:**
  * 비회원이 생성 요청 시 로그인 화면(`/login`)으로 안내한다.
  * 직접 입력 프롬프트가 공백이거나 허용 길이를 초과하면 `400 Bad Request`를 반환한다.
  * 일일 커스텀 생성 한도를 초과하면 `429 Too Many Requests`로 안내한다.
  * 준비된 버전과 로컬 처리기가 없으면 생성 불가를 안내하고 현재 컷을 유지한다.
* **사후 조건**으로 검증된 버전만 캐시에서 재사용한다.

---

## 9. 개발 WBS (Work Breakdown Structure, 12/11 ~ 12/23)

> 개별 문서: [WBS.md](./WBS.md)

| WBS ID | 대분류 (L1) | 중분류 (L2) | 세부 작업 (L3) | 영역 | 우선순위 | 선행 작업 | 기간 | 산출물 |
| :--- | :--- | :--- | :--- | :---: | :---: | :---: | :---: | :--- |
| **1.1.1** | 1.0 기획·설계 | 1.1 요구사항 | 서비스 컨셉·MoSCoW 확정 (캐릭터 커스텀·말풍선 4컷 포함) | PM/전원 | M | - | 12/11 | 전체 기획서 (`NEWSTOON_기획서.md`) |
| **1.1.2** | 1.0 기획·설계 | 1.1 요구사항 | 유스케이스 다이어그램 및 UC-01~UC-11 명세서 작성 | PM/전원 | M | 1.1.1 | 12/11 | `USE_CASE.md` |
| **1.2.1** | 1.0 기획·설계 | 1.2 외부 API | 정책브리핑 API 인증, Global Voices RSS 본문 및 이용 조건 확인, AI API 연동 준비 | BE | M | 1.1.1 | 12/11 | API 선정표, 테스트 응답 |
| **1.3.1** | 1.0 기획·설계 | 1.3 설계 | ERD(`character_style`, `newstoon_variant` 포함) 및 REST API 명세 | BE/FE | M | 1.1.2 | 12/14 | ERD, `schema-h2.sql`, API 명세 |
| **1.4.1** | 1.0 기획·설계 | 1.4 환경·UI | 화면 설계(홈·릴스·4컷판·캐릭터 선택) 및 STS(Java 21/Maven)·Vue 3 초기 세팅 | BE/FE | M | 1.3.1 | 12/14 | `pom.xml`, `package.json`, `tokens.css` |
| **2.1.1** | 2.0 백엔드 | 2.1 공통 인프라 | H2/MySQL 프로파일, MyBatis, 예외·CORS, MOCK 기본 설정과 사전 등록 규격 | BE | M | 1.4.1 | 12/15~16 | `application*.yml`, 기사·이미지 샘플 |
| **2.2.1** | 2.0 백엔드 | 2.2 인증·인가 | Spring Security Stateless + JWT 필터, 회원가입·로그인·내 정보 API | BE | M | 2.1.1 | 12/15~16 | `SecurityConfig`, `AuthController` |
| **2.3.1** | 2.0 백엔드 | 2.3 피드·인터랙션 | 피드 목록(대표 이미지), 상세(네 컷·자막·출처), 좋아요/북마크 토글, 댓글 CRUD API | BE | M/S | 2.1.1 | 12/16 | `NewsToonController`, `NewsToonMapper.xml` |
| **2.4.1** | 2.0 백엔드 | 2.4 AI 챗봇 | 기사별 근거 검색과 로컬 답변 API | BE/AI | S | 2.3.1 | 12/17 | `ChatService`, `ChatController` |
| **2.5.1** | 2.0 백엔드 | 2.5 배치 파이프라인 | 사전 제작 등록, 국내외 필수 수집·권리 판정, 관리자 수동 배치·한도·실패 처리 | BE/AI | M | 2.3.1 | 12/17~18 | `NewsToonBatchConfig`, `GlobalVoicesFeedClient`, `BatchController` |
| **2.6.1** | 2.0 백엔드 | 2.6 캐릭터 커스텀 | 프리셋·캐시 조회와 선택적 로컬 생성 | BE/AI | S | 2.5.1 | 12/18 | `StyleController`, `VariantService` |
| **3.1.1** | 3.0 프론트엔드 | 3.1 공통 기반 | Vue Router, Pinia(`auth`/`feed`), Axios JWT 인터셉터, Vite 프록시 | FE | M | 1.4.1 | 12/16 | `router`, `stores`, `api/client.js` |
| **3.2.1** | 3.0 프론트엔드 | 3.2 홈·피드 | 상단 메뉴(`홈`·`릴스`·`저장함`·`로그인`), 에디토리얼 홈·카테고리(국내 + **해외 `GLOBAL`**) 필터 | FE | M | 3.1.1 | 12/17 | `AppNav.vue`, `HomeView.vue` |
| **3.3.1** | 3.0 프론트엔드 | 3.3 릴스·4컷 뷰어 | 전용 릴스 뷰어(`/reels`), 4컷 자동 전환(`useCutPlayer`), 대화형 말풍선 오버레이, 4컷판(2×2) 전환 | FE | M/S | 3.1.1 | 12/18~21 | `ReelsView.vue`, `ReelsSlide.vue`, `ComicGrid.vue` |
| **3.4.1** | 3.0 프론트엔드 | 3.4 커스텀·시트 | **캐릭터·화풍 선택 패널(프리셋+직접 입력)**, 우측 액션 레일, 댓글·AI 챗봇·출처 바텀 시트 | FE | S | 3.3.1 | 12/21 | `StylePicker.vue`, `ContextSheet.vue` |
| **3.5.1** | 3.0 프론트엔드 | 3.5 인증·관리자 | 로그인/회원가입 화면, 저장함, 관리자 실행·단계별 상태 조회 | FE | M/S | 3.1.1, 2.5.1 | 12/21 | `AuthView.vue`, `BookmarksView.vue` |
| **4.1.1** | 4.0 통합·검증 | 4.1 백엔드 검증 | JUnit5 + MockMvc 테스트 (인증, 피드/인터랙션, 챗봇, 국내외 수집·이용 조건·등록 멱등성·MOCK·한도·실패 처리, 스타일 캐싱) | BE/QA | M | 2.6.1 | 12/22 | `*Test.java` |
| **4.2.1** | 4.0 통합·검증 | 4.2 프론트·E2E | Vitest 단위 테스트, 관리자 배치와 피드 연동·실제 GMS 실행 여부 기록, 반응형(1280/1440/375)·접근성 점검 | FE/QA | M | 3.5.1 | 12/22 | `useCutPlayer.spec.js`, 검증 리포트 |
| **5.1.1** | 5.0 시연·마무리 | 5.1 시연 환경 | 로컬 H2·사전 제작 자료 복원, 키 없는 기동, JAR/Vite 빌드와 스모크 테스트 | BE/FE | M | 4.1.1, 4.2.1 | 12/23 | 로컬 실행 패키지, 시연 점검표 |
| **5.2.1** | 5.0 시연·마무리 | 5.2 최종 산출물 | README·전체 기획서·시연 시나리오 및 최종 발표 자료 완료 | PM/전원 | M | 5.1.1 | 12/23 | 최종 발표 자료 일체 |

---

## 10. 개발 간트 차트 (Gantt Chart, 12/11 ~ 12/23)

> 개별 문서: [GANTT_CHART.md](./GANTT_CHART.md)

### 10.1. Mermaid 간트 차트

```mermaid
gantt
    title 뉴스툰 (NewsToon) 개발 일정 (12/11 ~ 12/23)
    dateFormat YYYY-MM-DD
    axisFormat %m/%d
    tickInterval 1day
    todayMarker off

    section 1.0 기획·설계
    1.1 요구사항·유스케이스          :w1a, 2026-12-11, 2026-12-12
    1.2 국내 정책 API·Global Voices RSS 검증      :w1b, 2026-12-11, 2026-12-12
    1.3 ERD·REST API 명세            :w1c, 2026-12-14, 2026-12-15
    1.4 UI 설계·STS/Vue 세팅         :w1d, 2026-12-14, 2026-12-15
    M1 설계 동결                     :milestone, after w1d, 0d

    section 2.0 백엔드
    2.1 로컬 H2·모드·등록 규격        :active, w2a, 2026-12-15, 2026-12-17
    사전 제작 기사와 4컷 검수          :seed, 2026-12-16, 2026-12-22
    2.2 Security + JWT 인증          :active, w2b, 2026-12-15, 2026-12-17
    2.3 피드·좋아요·북마크·댓글 API  :active, w2c, 2026-12-16, 2026-12-17
    2.4 기사별 검색과 로컬 응답        :active, w2d, 2026-12-17, 2026-12-18
    2.5 사전 등록·국내외 수동 배치    :crit, w2e, 2026-12-17, 2026-12-19
    2.6 캐릭터·화풍 커스텀·캐싱 API  :crit, w2f, 2026-12-18, 2026-12-19
    M2 등록·배치·핵심 API 완료        :milestone, after w2e, 0d

    section 3.0 프론트엔드
    3.1 Router·Pinia·Axios 세팅      :w3a, 2026-12-16, 2026-12-17
    3.2 홈 피드·카테고리 필터        :w3b, 2026-12-17, 2026-12-18
    3.3 전용 릴스·말풍선 4컷 뷰어    :crit, w3c, 2026-12-18, 2026-12-22
    3.4 캐릭터 선택·바텀 시트        :w3d, 2026-12-21, 2026-12-22
    3.5 인증·저장함·관리자 배치 현황   :w3e, 2026-12-21, 2026-12-22
    M3 프론트-백 연동 완료           :milestone, after w3e, 0d

    section 4.0 통합·검증
    4.1 백엔드 JUnit5 통합 테스트    :active, w4a, 2026-12-22, 2026-12-23
    4.2 프론트 Vitest·E2E·반응형     :active, w4b, 2026-12-22, 2026-12-23
    M4 품질 검증 완료                :milestone, after w4b, 0d

    section 5.0 시연·마무리
    5.1 로컬 자료 복원 및 빌드 점검   :crit, w5a, 2026-12-23, 2026-12-24
    5.2 최종 산출물·발표 자료        :w5b, 2026-12-23, 2026-12-24
    M5 최종 완료                     :milestone, after w5b, 0d
```

### 10.2. 일자별 일정 매트릭스 (`12/11 ~ 12/23`, 주말 버퍼)

| 단계 | 작업 | 12/11(금) | 12/14(월) | 12/15(화) | 12/16(수) | 12/17(목) | 12/18(금) | 12/21(월) | 12/22(화) | 12/23(수) |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **1.0** | 기획·유스케이스·API키 / ERD·UI·초기세팅 | ■ | ■ ◆ | · | · | · | · | · | · | · |
| **2.0** | 공통·JWT / 피드·댓글 / 사전 등록·수동 배치·챗봇 | · | · | ■ | ■ | ■ | ■ ◆ | · | · | · |
| **#61** | 국내외 사전 제작 자료 검수 | · | · | · | ■ | ■ | ■ | ■ | · | · |
| **3.0** | Vue 세팅 / 홈 / 릴스·말풍선 4컷 / 시트·인증·관리자 | · | · | · | ■ | ■ | ■ | ■ ◆ | · | · |
| **4.0** | 백엔드·프론트 통합 테스트 및 반응형·접근성 검증 | · | · | · | · | · | · | · | ■ ◆ | · |
| **5.0** | 로컬 자료 복원, 최종 빌드·시연, 발표 자료 | · | · | · | · | · | · | · | · | ■ ◆ |

---

## 11. 예상 리스크 및 대응 방안

| 리스크 영역 | 예상 문제 | 대응 방안 |
| :--- | :--- | :--- |
| **AI 이미지 내 한글 깨짐** | 이미지 생성 모델에 말풍선 한글 텍스트를 직접 그리면 오타·뭉개짐 발생 | **하이브리드 렌더링:** 이미지는 말풍선 없이 생성하고, 구조화된 대본 JSON을 Vue 만화 말풍선 레이어로 오버레이 |
| **캐릭터 저작권·안전 필터** | 특정 상표 캐릭터명 직접 입력 시 저작권 침해 및 OpenAI 안전 필터 차단 | **`StylePromptMapper`:** 프리셋 및 사용자 입력을 안전한 화풍·외형 특징 묘사(Style DNA)로 자동 변환 |
| **AI 생성 비용 및 대기 시간** | 실시간 생성이 늦어지거나 한도에 도달할 수 있다. | 검수된 피드를 먼저 제공하고 승인된 수동 실행만 허용한다. 생성 중에도 다른 기능을 시연한다. |
| **저작권 및 출처 누락** | 기사 무단 2차 가공·출처 미표기 시 법적 리스크 | 공공누리 제1유형 및 Global Voices 자체 기사 중 CC BY 적용 원문만 처리하고, 출처·원문 링크·기사별 라이선스와 재구성 표시를 확인 |
| **외신 오역·배경지식 누락** | 영문 외신 직역 시 한국 독자가 맥락을 이해하기 어려움 | Spring AI 대본 프롬프트에 **의역 + 해외 용어 쉬운 풀이** 규칙을 명시하고, 시청 중 AI 챗봇으로 즉석 배경 질문 지원 |
| **외부 서비스 장애** | 수집 실패, 인증 오류, 타임아웃 | 단계별 실패 원인을 기록한다. 미리 등록한 피드는 계속 제공하며 실제 생성 성공 여부는 별도 표시한다. |
