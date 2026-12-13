# 뉴스툰 (NewsToon) 전체 개발 기획서

> **"읽지 말고 넘겨보세요 — 국내 정책부터 해외 외신까지, 내가 원하는 캐릭터와 4컷 만화로 보는 AI 릴스 뉴스"**  
> 국내 공공 정책·시사 뉴스와 해외 글로벌 외신(The Guardian)을 AI가 한국어 대화형 말풍선 4컷 만화와 세로형 릴스(Reels)로 자동 변환하고, 사용자가 원하는 캐릭터·화풍으로 커스텀해 시청하며 AI 챗봇에 바로 질문할 수 있는 차세대 뉴스 소비 플랫폼

* **문서 버전:** v1.1 (전체 통합 기획서 — WBS · 간트 차트 · 유스케이스 포함)
* **개발 기간:** **2026-12-11 (금) ~ 2026-12-23 (수)** (총 13일 / 평일 9 영업일, 주말 버퍼)
* **기술 스택:** Eclipse(STS) · Java 21 · Maven · Spring Boot 3.4 · Spring Security(JWT) · MyBatis · Spring Batch · Spring AI · MySQL(로컬 H2) · Vue 3 · Vite · Pinia · Vue Router · Axios
* **개별 산출물 연계:** [WBS.md](./WBS.md) · [GANTT_CHART.md](./GANTT_CHART.md) · [USE_CASE.md](./USE_CASE.md)

---

## 1. 프로젝트 개요

* **프로젝트명:** 뉴스툰 (NewsToon)
* **서비스 한 줄 소개:** 딱딱한 국내 텍스트 뉴스와 언어 장벽이 있는 해외 외신을 AI 기반의 **한국어 대화형 4컷 만화**와 **세로형 릴스(Reels)** 로 재구성하고, **사용자가 원하는 캐릭터·화풍으로 직관적으로 이해**할 수 있게 돕는 웹 서비스
* **주요 타겟층:**
  * 텍스트 뉴스는 멀리하지만 릴스·쇼츠·웹툰은 매일 소비하는 **2030 세대**
  * 긴 기사나 전문 용어 때문에 뉴스 접근에 피로감을 느끼는 **시니어 및 시사 입문자**
  * 출퇴근 시간에 국내 정책·경제 이슈는 물론 **영어 원문 부담 없이 글로벌 IT·AI·경제 외신 트렌드**까지 빠르게 파악하고 싶은 **직장인·취업준비생**

### 1.1. 아이디어 구체화 (5가지 핵심 질문)

| 질문 | 뉴스툰(NewsToon) 정의 |
| :--- | :--- |
| **누구를 위한?** | 텍스트 위주 기사에 피로감을 느끼지만 숏폼(릴스/쇼츠)과 웹툰은 매일 소비하는 2030 세대·취준생·직장인 |
| **무엇을?** | 국내 주요 정책뉴스와 **해외 글로벌 외신(영문 기사)** 을 **한국어 대화형 말풍선이 담긴 4컷 만화**로 재구성해 **릴스(세로 스와이프)** 또는 **4컷 한눈에 보기**로 소비하고, **원하는 캐릭터·화풍으로 커스텀**할 수 있는 AI 뉴스 플랫폼 |
| **어떻게?** | **Spring Batch**로 공공데이터포털(국내)과 **The Guardian Open Platform(해외)** 기사를 주기 수집하고 **Spring AI**로 한국어 4컷 대본·이미지를 사전 생성해 DB에 적재하며, 사용자 요청 시 선택한 캐릭터·화풍(Style DNA)으로 리믹스 생성·캐싱해 **Vue 3** 웹 플레이어로 제공 |
| **왜 필요한가?** | 기존 뉴스 앱은 텍스트 피로도가 높고, 해외 IT·경제 외신은 영어 번역·배경지식 장벽까지 겹쳐 젊은 층의 뉴스 회피 현상이 심화되고 있으며 수동 제작으로는 속보성과 취향을 따라가기 어려움 |
| **차별점?** | ① 단순 요약이 아닌 **대화형 말풍선 4컷 만화 + 릴스 UX**<br>② **해외 외신 그림 이해(Global 4-Cut):** 영문 기사(The Guardian)를 번역 피로 없이 한국어 4컷 만화·시각 장면으로 직관적 이해<br>③ **사용자 지정 캐릭터·화풍 커스텀**(귀여운 파스텔 동물풍, 미국 2D 시트콤풍, 한국 웹툰풍, 직접 입력)으로 개인화된 뉴스 경험 제공<br>④ **Spring Batch 사전 생성 + 스타일 캐싱 구조**로 응답 지연과 AI API 비용 통제<br>⑤ **공공누리 제1유형 + The Guardian Open Platform** 합법 파이프라인 및 **문맥 기반 AI Q&A 챗봇** 결합 |

---

## 2. 기획 배경 및 문제 정의

1. **텍스트 뉴스의 높은 진입장벽:** 기사 본문이 길고 행정·경제 용어가 딱딱해 모바일 환경에서 끝까지 읽는 비율이 낮음.
2. **숏폼·시각 중심 소비 패턴:** 인스타그램 릴스, 유튜브 쇼츠, 웹툰 등 직관적·시각적 콘텐츠 소비가 일상화됨.
3. **기존 AI 뉴스 요약의 한계와 획일성:** 단순 3줄 요약은 흥미를 끌기 어렵고, 고정된 화풍의 콘텐츠는 사용자 취향에 따른 몰입감을 주기 어려움.
4. **외신(해외 뉴스)의 언어·배경지식 장벽:** 글로벌 AI·테크·경제 흐름은 영문 외신에서 가장 먼저 나오지만, 번역기 위주의 텍스트 독해는 피로감이 커 직관적인 그림·만화 형태로 풀어주는 경험이 부족함.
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
* **뷰어 모드 전환:** 상단 토글로 **「릴스 보기(1컷씩 3.5초 자동 전환 + Ken Burns 모션)」** 와 **「4컷 한눈에(2×2 만화판)」** 를 자유롭게 전환.

### 3.2. 사용자 지정 캐릭터·화풍 커스텀 뉴스툰 (핵심 추가 기능)
* **기능 개요:** 사용자가 뉴스를 볼 때 기본 화풍 대신 **원하는 캐릭터와 디자인 스타일을 선택하거나 직접 입력**해, 해당 캐릭터의 말투와 화풍으로 4컷 만화를 생성·시청하는 기능.
* **기본 제공 프리셋 & 저작권 안전 변환(Style DNA):**
  * OpenAI 등 이미지 모델에 실제 저작권·상표 캐릭터명(`Chiikawa`, `Simpsons` 등)을 그대로 넣으면 정책 필터에 차단되므로, 백엔드 `StylePromptMapper`가 **화풍·외형 특징 묘사(Style DNA)** 로 자동 안전 변환해 전달.

| 스타일 키 (`style_key`) | 사용자 표시명 | 캐릭터 말투 톤 | 이미지 생성 Style DNA (안전 변환 프롬프트) |
| :--- | :--- | :--- | :--- |
| `EDITORIAL` *(기본)* | 뉴스툰 오리지널 | 친절하고 명료한 앵커 톤 | Clean Korean editorial webtoon, crisp ink outlines, warm muted gouache palette |
| `PASTEL_CUTE` | 귀염 뽀짝 파스텔풍 *(치이카와 느낌)* | 순수하고 다정한 감탄형 말투 | Adorable round chubby plush-like tiny animal characters, soft hand-drawn crayon lines, pastel watercolor |
| `SITCOM_2D` | 2D 가족 시트콤풍 *(심슨 느낌)* | 위트 있고 직설적인 풍자 대화체 | Bold black ink outlines, flat vibrant cel-shaded 2D American sitcom cartoon style, lively expressions |
| `RETRO_COMIC` | 90년대 레트로 만화풍 | 정겹고 유쾌한 신문 4컷 만화체 | Classic 1990s Korean newspaper 4-panel comic strip, warm halftone texture, expressive ink strokes |
| `CUSTOM` | 사용자 직접 입력 | 입력한 캐릭터 역할 반영 | 사용자가 입력한 캐릭터·화풍 키워드(예: "안경 쓴 고양이 기자")를 안전 필터 검증 후 스타일 프리픽스와 합성 |

* **성능 및 비용 통제 (캐싱 + 일일 한도):**
  * 동일 `(toon_id, style_key)` 프리셋 조합은 `newstoon_variant` 테이블에 캐싱하여 최초 1회 생성 후 다른 사용자에게 즉시 제공(AI API 중복 호출 방지).
  * 사용자 직접 입력(`CUSTOM`)은 1인당 일일 생성 횟수 제한(예: 일 3회) 및 API 키 미설정 시 선택한 캐릭터 말투·테마 프레임이 즉시 반영되는 로컬 폴백 제공.

### 3.3. 해외 외신(The Guardian) 그림 이해 파이프라인 & AI 챗봇
* **외국 뉴스를 그림으로 직관 이해 (`GLOBAL` 해외 카테고리):**
  * **The Guardian Open Platform API**를 통해 영문 글로벌 IT·AI·경제·환경 기사의 원문(`bodyText`)을 합법적으로 수집.
  * Spring AI `ChatClient`가 단순 직역이 아니라 **한국 독자 눈높이에 맞춘 4컷 기승전결 대화 대본**으로 각색(낯선 해외 제도·기업 배경을 컷 대사 속에 자연스럽게 녹여 설명)하고, `ImageModel`로 직관적인 4컷 그림을 생성.
  * 사용자는 영어 기사를 읽지 않고도 **4컷 만화 릴스만으로 글로벌 이슈의 맥락을 한눈에 파악**할 수 있으며, 출처 패널에서 **The Guardian 영문 원문 링크**로 바로 이동하거나 AI 챗봇에게 *"이 기사에서 나온 해외 용어나 배경이 뭐야?"* 라고 바로 질문 가능.
  * **캐릭터 커스텀과의 시너지:** 영국·미국 외신을 `2D 가족 시트콤풍`이나 `귀염 뽀짝 파스텔풍` 등 원하는 캐릭터 버전으로 바꿔 감상하는 차별화된 UX 제공.
* **문맥 기반 Q&A 챗봇:** 현재 시청 중인 국내·해외 뉴스툰의 요약과 4컷 대본을 System Prompt에 주입해 할루시네이션을 최소화한 답변 제공(바텀 시트/사이드 드로어 UI).
* **출처·저작권 준수:** 국내 기사는 **공공누리 제1유형 기관명·원문 링크**, 해외 기사는 **The Guardian 출처·영문 원문 링크**를 카드·릴스 오버레이·출처 바텀 시트에 필수 노출.

---

## 4. 시스템 아키텍처 및 기술 스택

### 4.1. 시스템 아키텍처 다이어그램

```mermaid
flowchart TB
    subgraph Client["Front-End (Vue 3 · Vite · Pinia · Axios)"]
        UI_Home["홈 피드 / 카테고리 필터"]
        UI_Reels["전용 릴스 뷰어 (/reels) & 4컷 만화판"]
        UI_Custom["캐릭터·화풍 커스텀 선택 UI"]
        UI_Sheet["바텀 시트 (댓글 · AI 챗봇 · 공공누리 출처)"]
    end

    subgraph Server["Back-End (STS · Java 21 · Maven · Spring Boot 3.4)"]
        SEC["Spring Security + JWT Filter"]
        API_Toon["NewsToon / Interaction / Comment Controller"]
        API_Style["Character Style & Remix Controller"]
        API_Chat["Context AI Chat Controller"]
        BATCH["Spring Batch (NewsToonCreateJob)"]
        MAPPER["StylePromptMapper (Style DNA 변환)"]
        DB_Layer["MyBatis Mapper"]
    end

    subgraph Storage["Database & Static Storage"]
        DB[("MySQL 8 / H2 (로컬)")]
        FS["로컬 이미지 스토리지 (uploads/images/toons)"]
    end

    subgraph External["External APIs"]
        PUB[["공공데이터포털 API (국내·공공누리 1유형)"]]
        GUARD[["The Guardian Open Platform (해외 외신)"]]
        AI_LLM[["Spring AI ChatClient (번역·4컷 대본·챗봇)"]]
        AI_IMG[["Spring AI ImageModel (컷 이미지)"]]
    end

    Client -->|REST API / JWT| SEC
    SEC --> API_Toon
    SEC --> API_Style
    SEC --> API_Chat
    SEC --> BATCH

    API_Toon --> DB_Layer
    API_Style --> MAPPER
    MAPPER --> AI_LLM
    MAPPER --> AI_IMG
    API_Style --> DB_Layer
    API_Style --> FS

    API_Chat --> DB_Layer
    API_Chat --> AI_LLM

    BATCH --> PUB
    BATCH --> GUARD
    BATCH --> AI_LLM
    BATCH --> AI_IMG
    BATCH --> DB_Layer
    BATCH --> FS

    DB_Layer --> DB
```

### 4.2. 뉴스 데이터 수집 API 비교 및 선정 전략

| API / 소스 | 비용 및 한도 | 본문 제공 여부 | AI 가공·DB 저장 가능 여부 | 선정 결과 |
| :--- | :--- | :--- | :--- | :---: |
| **공공데이터포털 정책뉴스·보도자료 API**<br>*(문체부 정책브리핑, 과기정통부 등)* | 무료 (자동 승인) | **원문 전체 제공** | **가능 (공공누리 제1유형: 출처 표시 시 2차적 저작물 작성 및 DB 저장 합법)** | **국내 메인 채택** |
| **The Guardian Open Platform** *(해외)* | 무료 (비영리/개발) | **영문 원문 전체 제공** | **가능 (비영리·포트폴리오 범위 내 한국어 각색 및 4컷 만화 시각화)** | **해외(GLOBAL) 채택** |
| **네이버 뉴스 검색 API** | 무료 (일 25,000건) | 요약문 일부만 제공 | **불가** *(2026년 9월 약관 개정으로 AI 입력·요약·DB 장기 저장 금지)* | **제외** |
| **NewsAPI.org** | 무료 (`localhost` 전용) | 일부만 제공 | 배포 환경 차단 | **제외** |

---

## 5. MoSCoW 우선순위 분류 (개발 범위 확정)

| 우선순위 | 기준 | 뉴스툰(NewsToon) 해당 기능 |
| :---: | :--- | :--- |
| **M**<br>*(Must Have)* | 서비스 성립 필수 (MVP 핵심) | • **회원 인증/인가:** 회원가입, 로그인, JWT 보안 처리 (Spring Security)<br>• **뉴스툰 배치 파이프라인:** 공공데이터포털 API 수집 → AI 4컷 대본·이미지 생성 → DB 적재 (Spring Batch + Spring AI + MyBatis)<br>• **전용 릴스 뷰어(`/reels`) & 홈 피드:** 세로 스와이프, 컷 자동 전환 Ken Burns 모션, 대화형 말풍선/자막 출력<br>• **카테고리 조회 & 공공누리 출처:** 정책/경제/IT/사회 필터 및 출처 기관명·원문 링크 필수 노출 |
| **S**<br>*(Should Have)* | 핵심 차별화·완성도 기능 | • **해외 외신 그림 이해 (`GLOBAL`):** The Guardian API 영문 원문 수집 → 한국어 대화형 4컷 만화 자동 각색·시각화 및 영문 원문 출처 연결<br>• **사용자 지정 캐릭터·화풍 커스텀:** 프리셋(파스텔 동물풍, 2D 시트콤풍, 레트로 등) 및 직접 입력 캐릭터로 4컷 만화 생성·캐싱 + **4컷 한눈에 보기(2×2)** 전환<br>• **사용자 인터랙션:** 좋아요 토글, 북마크(저장함), 한 줄 댓글 작성/삭제<br>• **문맥 기반 AI 챗봇:** 현재 국내·해외 뉴스툰 기반 용어·배경 Q&A (바텀 시트, 로컬 폴백 포함)<br>• **배치 실패 복구 및 관리자 실행:** Retry/Skip 예외 복구 및 `ROLE_ADMIN` 수동 트리거 |
| **C**<br>*(Could Have)* | 여유 시 추가 | • **사용자 기본 선호 캐릭터 저장:** 마이페이지에서 선호 화풍 기본값 설정<br>• **맞춤형 추천 피드:** 좋아요·카테고리 이력 기반 정렬<br>• **공유 기능:** 뉴스툰 링크 복사 및 4컷 이미지 저장 |
| **W**<br>*(Won't Have)* | 이번 범위 제외 | • TTS 음성 합성·오디오 재생<br>• FFmpeg 기반 MP4 동영상 렌더링<br>• 외부 SNS(인스타그램/유튜브) 자동 업로드 API 연동<br>• 사용자 직접 만화 드로잉·편집 툴 |

---

## 6. 데이터베이스 설계 (ERD)

### 6.1. ERD 다이어그램

```mermaid
erDiagram
    users ||--o{ user_like : "좋아요"
    users ||--o{ user_bookmark : "북마크"
    users ||--o{ comment : "작성"
    users ||--o{ newstoon_variant : "커스텀 생성"
    newstoon ||--o{ newstoon_cut : "기본 4컷 보유"
    newstoon ||--o{ newstoon_variant : "캐릭터 버전 보유"
    newstoon ||--o{ user_like : "대상"
    newstoon ||--o{ user_bookmark : "대상"
    newstoon ||--o{ comment : "대상"
    character_style ||--o{ newstoon_variant : "화풍 적용"
    newstoon_variant ||--o{ newstoon_cut : "커스텀 4컷 보유"

    users {
        BIGINT user_id PK
        VARCHAR email UK
        VARCHAR password
        VARCHAR nickname
        VARCHAR role
        VARCHAR preferred_style_key
        TIMESTAMP created_at
    }
    newstoon {
        BIGINT toon_id PK
        VARCHAR title
        VARCHAR category
        VARCHAR source_lang
        TEXT summary
        VARCHAR source_name
        VARCHAR source_url UK
        INT view_count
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
        VARCHAR speaker_name
        VARCHAR bubble_type
        TEXT caption_text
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
    comment {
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
| **`newstoon`** | 뉴스툰 메타데이터(제목, 카테고리 `POLICY`/`ECONOMY`/`IT`/`SOCIETY`/`GLOBAL`, 원문 언어 `KO`/`EN`, 요약, 출처 기관·매체명, 유니크 원문 URL, 조회수) |
| **`character_style`** | 기본 제공 캐릭터·화풍 프리셋 목록 및 저작권 안전 변환용 `style_dna_prompt`, 말투 가이드 |
| **`newstoon_variant`** | 특정 뉴스툰에 사용자 지정 캐릭터·화풍을 적용해 생성·캐싱된 버전 정보 (`(toon_id, style_key)` 캐시 재사용) |
| **`newstoon_cut`** | 컷별 이미지 URL, 화자(`speaker_name`), 말풍선 타입(`SPEECH`/`THOUGHT`/`NARRATION`), 대사·자막 텍스트 |
| **`user_like` / `user_bookmark` / `comment`** | 사용자 인터랙션(복합 유니크 키로 중복 좋아요·북마크 방지) 및 300자 한 줄 댓글 |

---

## 7. REST API 명세 요약

| 영역 | 메서드 및 경로 | 인증 | 설명 |
| :--- | :--- | :---: | :--- |
| 인증 | `POST /api/auth/signup`, `POST /api/auth/login`, `GET /api/auth/me` | 선택/필요 | 회원가입, JWT 발급, 내 정보 조회 |
| 피드 목록 | `GET /api/toons?category=ALL&page=0&size=20` | 불필요 | 카테고리별 카드와 대표 이미지, 출처, 페이지 정보를 반환한다. |
| 뉴스툰 상세 | `GET /api/toons/{toonId}` | 불필요 | 카드에 본편 네 컷과 자막을 더한다. 목록·상세 조회와 미리 불러오기는 시청 횟수에 반영하지 않는다. |
| 시청 기록 (2차 통계) | `POST /api/toons/{toonId}/view-events` | 선택 | 본편 시작과 마무리 도달을 별도 이벤트로 기록한다. 같은 보기 세션과 뉴스툰에서 같은 이벤트는 한 번만 집계한다. |
| **캐릭터 커스텀** | `GET /api/styles` | 불필요 | 기본 캐릭터·화풍 프리셋 목록 조회 |
| **캐릭터 커스텀** | `GET /api/toons/{toonId}/variants?styleKey=` | 선택 | 특정 뉴스툰의 캐릭터 버전 4컷 조회(캐시 히트 시 즉시 반환) |
| **캐릭터 커스텀** | `POST /api/toons/{toonId}/variants` | 필요 | `{ styleKey, customPrompt }`로 대화형 말풍선 4컷 만화 생성(캐시 또는 신규 AI 생성) |
| 인터랙션 | `POST /api/toons/{toonId}/like`, `POST /api/toons/{toonId}/bookmark`, `GET /api/users/me/bookmarks` | 필요 | 좋아요·북마크 토글 및 내 저장함 목록 |
| 댓글 | `GET/POST /api/toons/{toonId}/comments`, `DELETE /api/comments/{commentId}` | 조회 불필요 / 작성·삭제 필요 | 댓글 조회, 등록(1~300자), 본인 댓글 삭제 |
| AI 챗봇 | `POST /api/toons/{toonId}/chat` | 선택 | 현재 뉴스툰 문맥 기반 AI Q&A (로컬 폴백 지원) |
| 배치 | `POST /api/batch/run` | 필요 (`ADMIN`) | `NewsToonCreateJob` 수동 실행 및 처리 건수 반환 |

---

## 8. 유스케이스 (Use Case)

> 개별 문서: [USE_CASE.md](./USE_CASE.md)

### 8.1. 액터 (Actor) 정의
| 액터 | 유형 | 역할 및 권한 |
| :--- | :---: | :--- |
| **비회원 (Guest)** | 주 액터 | 홈 피드·카테고리 탐색, 릴스·4컷 시청, 공공누리 출처 확인, AI 챗봇 질문, 댓글 조회, 회원가입·로그인 |
| **일반 회원 (User)** | 주 액터 | 비회원 기능 + **사용자 지정 캐릭터·화풍 4컷 생성**, 좋아요, 북마크/저장함, 댓글 작성·본인 삭제 |
| **관리자 (Admin)** | 주 액터 | 일반 회원 기능 + `NewsToonCreateJob` 수동 배치 실행 |
| **배치 스케줄러** | 시스템 액터 | 정해진 스케줄(오전 7시/오후 6시)로 뉴스툰 자동 생성 배치 트리거 |
| **공공 API / The Guardian / Spring AI** | 외부 시스템 | 국내 공공누리 제1유형 기사 + **해외 영문 외신 원문(The Guardian)** 제공 / 한국어 각색 4컷 대화형 대본·캐릭터 이미지·챗봇 답변 생성 |

### 8.2. 유스케이스 다이어그램

```mermaid
flowchart LR
    Guest["비회원 (Guest)"]
    User["일반 회원 (User)"]
    Admin["관리자 (Admin)"]
    Scheduler["배치 스케줄러"]
    PublicAPI[["공공데이터포털 API (국내)"]]
    GuardianAPI[["The Guardian API (해외 외신)"]]
    SpringAI[["Spring AI (LLM/Image)"]]

    User -->|일반화| Guest
    Admin -->|일반화| User

    subgraph System["뉴스툰 (NewsToon) 시스템"]
        UC01(["UC-01 회원가입 / 로그인"])
        UC02(["UC-02 홈 피드 및 카테고리 탐색"])
        UC03(["UC-03 릴스·4컷 만화 시청"])
        UC04(["UC-04 공공누리 출처·원문 확인"])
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
    UC09 --> GuardianAPI
    UC09 --> SpringAI
    UC11 --> SpringAI
```

### 8.3. 유스케이스 목록 및 핵심 상세 명세

| ID | 유스케이스명 | 액터 | 우선순위 | 핵심 흐름 요약 |
| :--- | :--- | :--- | :---: | :--- |
| **UC-01** | 회원가입 및 로그인 | 비회원 | M | 이메일 중복 검증·BCrypt 암호화 가입 → JWT 발급 및 Axios 헤더 자동 주입 |
| **UC-02** | 홈 피드 및 카테고리 탐색 | 비회원, 회원 | M | 대표 이미지로 목록 표시, 전체·국내·정책·경제·IT·사회·해외 필터링, 선택한 기사의 상세로 네 컷 미리보기 |
| **UC-03** | 릴스·4컷 만화 시청 | 비회원, 회원 | M | 상세 응답으로 표지 → 본편 네 컷(3.5초 간격) → 마무리와 출처를 구성하고 본편만 2×2 보기로 전환 |
| **UC-04** | 출처 및 원문 확인 (국내/해외) | 비회원, 회원 | M | 국내 공공누리 제1유형 / 해외 The Guardian 출처 상시 노출 + 원문 링크 새 탭 열람 |
| **UC-05** | 문맥 기반 AI 챗봇 질문 | 비회원, 회원, AI | S | 현재 뉴스툰 요약·4컷 대본 기반 Q&A (API 미설정·오류 시 로컬 폴백) |
| **UC-06** | 좋아요 토글 | 회원 | S | `user_like` 토글 및 최신 좋아요 수 즉시 반영 |
| **UC-07** | 북마크 및 저장함 관리 | 회원 | S | `user_bookmark` 토글 + `/bookmarks` 저장함 목록 조회·재시청 |
| **UC-08** | 한 줄 댓글 조회·작성·삭제 | 비회원(조회), 회원 | S | 댓글 목록 조회, 1~300자 등록, 본인 댓글만 삭제(타인 삭제 시 `403`) |
| **UC-09** | 뉴스툰 자동 생성 배치 (국내·해외) | 스케줄러, 공공/외신 API, AI | M | 공공 API(국내) + **The Guardian(해외 영문 기사)** 수집 → 중복 스킵 → 한국어 각색 4컷 생성(Retry/Skip) → DB 적재 |
| **UC-10** | 관리자 수동 배치 실행 | 관리자 | S | `ROLE_ADMIN` 권한 확인 후 `NewsToonCreateJob` 즉시 실행·결과 요약 반환 |
| **UC-11** | **사용자 지정 캐릭터·화풍 4컷 생성** | **회원, AI** | **S** | **프리셋 선택 또는 캐릭터/화풍 직접 입력 → Style DNA 안전 변환 → 캐시 조회 또는 AI 대화형 4컷 생성 후 릴스/4컷판 즉시 반영** |

#### UC-11 상세 명세 — 사용자 지정 캐릭터·화풍 4컷 생성
* **액터:** 일반 회원, Spring AI
* **사전 조건:** 유효한 JWT 로그인 상태이며, 대상 뉴스툰(`toonId`)이 DB에 존재한다.
* **기본 흐름 (Main Flow):**
  1. 사용자가 릴스 또는 홈 화면에서 **`캐릭터 바꾸기`** 버튼을 눌러 스타일 선택 패널을 연다.
  2. 기본 프리셋(`귀염 뽀짝 파스텔풍`, `2D 가족 시트콤풍`, `90년대 레트로 만화풍` 등) 중 하나를 선택하거나, 원하는 캐릭터·화풍 설명을 직접 입력한다.
  3. 프론트엔드가 `POST /api/toons/{toonId}/variants`를 호출한다.
  4. 백엔드가 프리셋 요청인 경우 `newstoon_variant` 캐시를 먼저 조회해, 이미 생성된 버전이 있으면 추가 AI 호출 없이 즉시 반환한다.
  5. 신규 생성이 필요하면 `StylePromptMapper`가 저작권 명칭을 안전한 **Style DNA**로 변환하고, `ChatClient`로 해당 캐릭터 말투가 반영된 4컷 대화형 대본(`speaker`, `bubbleType`, `captionText`)을 생성한 뒤 `ImageModel`로 4컷 이미지를 생성해 저장한다.
  6. 생성된 `newstoon_variant`와 4컷을 반환하고, 뷰어가 선택한 캐릭터 버전의 말풍선 4컷 만화로 즉시 전환한다.
* **대안/예외 흐름:**
  * 비회원이 생성 요청 시 로그인 화면(`/login`)으로 안내한다.
  * 직접 입력 프롬프트가 공백이거나 허용 길이를 초과하면 `400 Bad Request`를 반환한다.
  * 일일 커스텀 생성 한도를 초과하면 `429 Too Many Requests`로 안내한다.
  * AI API 키가 미설정된 로컬 환경에서는 선택한 캐릭터 말투와 스타일 프레임이 반영된 폴백 대화형 4컷을 반환한다.
* **사후 조건:** 생성된 캐릭터 버전이 DB에 캐싱되어 재방문 및 타 사용자 조회 시 즉시 재사용된다.

---

## 9. 개발 WBS (Work Breakdown Structure, 12/11 ~ 12/23)

> 개별 문서: [WBS.md](./WBS.md)

| WBS ID | 대분류 (L1) | 중분류 (L2) | 세부 작업 (L3) | 영역 | 우선순위 | 선행 작업 | 기간 | 산출물 |
| :--- | :--- | :--- | :--- | :---: | :---: | :---: | :---: | :--- |
| **1.1.1** | 1.0 기획·설계 | 1.1 요구사항 | 서비스 컨셉·MoSCoW 확정 (캐릭터 커스텀·말풍선 4컷 포함) | PM/전원 | M | - | 12/11 | 전체 기획서 (`NEWSTOON_PROPOSAL.md`) |
| **1.1.2** | 1.0 기획·설계 | 1.1 요구사항 | 유스케이스 다이어그램 및 UC-01~UC-11 명세서 작성 | PM/전원 | M | 1.1.1 | 12/11 | `USE_CASE.md` |
| **1.2.1** | 1.0 기획·설계 | 1.2 외부 API | 공공누리 제1유형 · **The Guardian(해외)** · AI API 검토 및 키 발급 | BE | M | 1.1.1 | 12/11 | API 선정표, 테스트 응답 |
| **1.3.1** | 1.0 기획·설계 | 1.3 설계 | ERD(`character_style`, `newstoon_variant` 포함) 및 REST API 명세 | BE/FE | M | 1.1.2 | 12/14 | ERD, `schema.sql`, API 명세 |
| **1.4.1** | 1.0 기획·설계 | 1.4 환경·UI | 화면 설계(홈·릴스·4컷판·캐릭터 선택) 및 STS(Java 21/Maven)·Vue 3 초기 세팅 | BE/FE | M | 1.3.1 | 12/14 | `pom.xml`, `package.json`, `tokens.css` |
| **2.1.1** | 2.0 백엔드 | 2.1 공통 인프라 | H2/MySQL 프로파일, MyBatis, 예외·CORS, 시드 데이터(뉴스툰·스타일 프리셋) | BE | M | 1.4.1 | 12/15 | `application*.yml`, `data.sql` |
| **2.2.1** | 2.0 백엔드 | 2.2 인증·인가 | Spring Security Stateless + JWT 필터, 회원가입·로그인·내 정보 API | BE | M | 2.1.1 | 12/15~16 | `SecurityConfig`, `AuthController` |
| **2.3.1** | 2.0 백엔드 | 2.3 피드·인터랙션 | 피드 목록(대표 이미지), 상세(네 컷·자막·출처), 좋아요/북마크 토글, 댓글 CRUD API | BE | M/S | 2.1.1 | 12/16 | `NewsToonController`, `NewsToonMapper.xml` |
| **2.4.1** | 2.0 백엔드 | 2.4 AI 챗봇 | 뉴스툰 문맥 System Prompt, Spring AI `ChatClient` + 로컬 폴백 API | BE/AI | S | 2.3.1 | 12/17 | `ChatService`, `ChatController` |
| **2.5.1** | 2.0 백엔드 | 2.5 배치 파이프라인 | 공공 API + **The Guardian 외신 Reader**, 중복 필터, 한국어 각색 4컷 대본·이미지 Processor, Retry/Skip | BE/AI | M/S | 2.3.1 | 12/17~18 | `NewsToonBatchConfig`, `GuardianNewsClient`, `BatchController` |
| **2.6.1** | 2.0 백엔드 | 2.6 캐릭터 커스텀 | `StylePromptMapper`(Style DNA 변환), 프리셋 조회·리믹스 생성·캐싱 API | BE/AI | S | 2.5.1 | 12/18 | `StyleController`, `VariantService` |
| **3.1.1** | 3.0 프론트엔드 | 3.1 공통 기반 | Vue Router, Pinia(`auth`/`feed`), Axios JWT 인터셉터, Vite 프록시 | FE | M | 1.4.1 | 12/16 | `router`, `stores`, `api/client.js` |
| **3.2.1** | 3.0 프론트엔드 | 3.2 홈·피드 | 상단 메뉴(`홈`·`릴스`·`저장함`·`로그인`), 에디토리얼 홈·카테고리(국내 + **해외 `GLOBAL`**) 필터 | FE | M | 3.1.1 | 12/17 | `AppNav.vue`, `HomeView.vue` |
| **3.3.1** | 3.0 프론트엔드 | 3.3 릴스·4컷 뷰어 | 전용 릴스 뷰어(`/reels`), 4컷 자동 전환(`useCutPlayer`), 대화형 말풍선 오버레이, 4컷판(2×2) 전환 | FE | M/S | 3.1.1 | 12/18~21 | `ReelsView.vue`, `ReelsSlide.vue`, `ComicGrid.vue` |
| **3.4.1** | 3.0 프론트엔드 | 3.4 커스텀·시트 | **캐릭터·화풍 선택 패널(프리셋+직접 입력)**, 우측 액션 레일, 댓글·AI 챗봇·출처 바텀 시트 | FE | S | 3.3.1 | 12/21 | `StylePicker.vue`, `ContextSheet.vue` |
| **3.5.1** | 3.0 프론트엔드 | 3.5 인증·저장함 | 로그인/회원가입 화면, 토큰 관리, 북마크 저장함(`/bookmarks`) | FE | M/S | 3.1.1 | 12/21 | `AuthView.vue`, `BookmarksView.vue` |
| **4.1.1** | 4.0 통합·검증 | 4.1 백엔드 검증 | JUnit5 + MockMvc 테스트 (인증, 피드/인터랙션, 챗봇, 배치 멱등성, 스타일 캐싱) | BE/QA | M | 2.6.1 | 12/22 | `*Test.java` |
| **4.2.1** | 4.0 통합·검증 | 4.2 프론트·E2E | Vitest 단위 테스트, 프론트-백 실시간 연동, 반응형(1280/1440/375)·접근성 점검 | FE/QA | M | 3.5.1 | 12/22 | `useCutPlayer.spec.js`, 검증 리포트 |
| **5.1.1** | 5.0 배포·마무리 | 5.1 운영 전환·배포 | MySQL 전환, 실 API 키(`application-local.yml`) 연동, JAR/Vite 빌드 및 스모크 테스트 | BE/FE | M | 4.1.1, 4.2.1 | 12/23 | 배포 패키지, 운영 점검표 |
| **5.2.1** | 5.0 배포·마무리 | 5.2 최종 산출물 | README·전체 기획서·시연 시나리오 및 최종 발표 자료 완료 | PM/전원 | M | 5.1.1 | 12/23 | 최종 발표 자료 일체 |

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
    1.2 공공누리/AI API 키 발급      :w1b, 2026-12-11, 2026-12-12
    1.3 ERD·REST API 명세            :w1c, 2026-12-14, 2026-12-15
    1.4 UI 설계·STS/Vue 세팅         :w1d, 2026-12-14, 2026-12-15
    M1 설계 동결                     :milestone, after w1d, 0d

    section 2.0 백엔드
    2.1 DB·MyBatis·시드·프리셋       :active, w2a, 2026-12-15, 2026-12-16
    2.2 Security + JWT 인증          :active, w2b, 2026-12-15, 2026-12-17
    2.3 피드·좋아요·북마크·댓글 API  :active, w2c, 2026-12-16, 2026-12-17
    2.4 Spring AI 챗봇·폴백          :active, w2d, 2026-12-17, 2026-12-18
    2.5 Spring Batch + AI 파이프라인 :crit, w2e, 2026-12-17, 2026-12-19
    2.6 캐릭터·화풍 커스텀·캐싱 API  :crit, w2f, 2026-12-18, 2026-12-19
    M2 백엔드 완료                   :milestone, after w2f, 0d

    section 3.0 프론트엔드
    3.1 Router·Pinia·Axios 세팅      :w3a, 2026-12-16, 2026-12-17
    3.2 홈 피드·카테고리 필터        :w3b, 2026-12-17, 2026-12-18
    3.3 전용 릴스·말풍선 4컷 뷰어    :crit, w3c, 2026-12-18, 2026-12-22
    3.4 캐릭터 선택·바텀 시트        :w3d, 2026-12-21, 2026-12-22
    3.5 인증·저장함 (/bookmarks)     :w3e, 2026-12-21, 2026-12-22
    M3 프론트-백 연동 완료           :milestone, after w3e, 0d

    section 4.0 통합·검증
    4.1 백엔드 JUnit5 통합 테스트    :active, w4a, 2026-12-22, 2026-12-23
    4.2 프론트 Vitest·E2E·반응형     :active, w4b, 2026-12-22, 2026-12-23
    M4 품질 검증 완료                :milestone, after w4b, 0d

    section 5.0 배포·마무리
    5.1 MySQL·실API 전환 및 빌드     :crit, w5a, 2026-12-23, 2026-12-24
    5.2 최종 산출물·발표 자료        :w5b, 2026-12-23, 2026-12-24
    M5 최종 완료                     :milestone, after w5b, 0d
```

### 10.2. 일자별 일정 매트릭스 (`12/11 ~ 12/23`, 주말 버퍼)

| 단계 | 작업 | 12/11(금) | 12/14(월) | 12/15(화) | 12/16(수) | 12/17(목) | 12/18(금) | 12/21(월) | 12/22(화) | 12/23(수) |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **1.0** | 기획·유스케이스·API키 / ERD·UI·초기세팅 | ■ | ■ ◆ | · | · | · | · | · | · | · |
| **2.0** | 공통·JWT / 피드·댓글 / 챗봇·배치·캐릭터 커스텀 | · | · | ■ | ■ | ■ | ■ ◆ | · | · | · |
| **3.0** | Vue 세팅 / 홈 / 릴스·말풍선 4컷 / 캐릭터 UI·시트·인증 | · | · | · | ■ | ■ | ■ | ■ ◆ | · | · |
| **4.0** | 백엔드·프론트 통합 테스트 및 반응형·접근성 검증 | · | · | · | · | · | · | · | ■ ◆ | · |
| **5.0** | MySQL·실API 점검, 최종 빌드·배포, 발표 자료 | · | · | · | · | · | · | · | · | ■ ◆ |

---

## 11. 예상 리스크 및 대응 방안

| 리스크 영역 | 예상 문제 | 대응 방안 |
| :--- | :--- | :--- |
| **AI 이미지 내 한글 깨짐** | 이미지 생성 모델에 말풍선 한글 텍스트를 직접 그리면 오타·뭉개짐 발생 | **하이브리드 렌더링:** 이미지는 말풍선 없이 생성하고, 구조화된 대본 JSON을 Vue 만화 말풍선 레이어로 오버레이 |
| **캐릭터 저작권·안전 필터** | 특정 상표 캐릭터명 직접 입력 시 저작권 침해 및 OpenAI 안전 필터 차단 | **`StylePromptMapper`:** 프리셋 및 사용자 입력을 안전한 화풍·외형 특징 묘사(Style DNA)로 자동 변환 |
| **AI 생성 비용 및 대기 시간** | 사용자마다 매번 4장 이미지를 실시간 생성하면 비용·지연 급증 | **사전 배치 + `(toon_id, style_key)` DB 캐싱** + 커스텀 직접 입력 1인 일일 횟수 제한(Rate Limit) |
| **저작권 및 출처 누락** | 기사 무단 2차 가공·출처 미표기 시 법적 리스크 | 국내는 **공공누리 제1유형 API**, 해외는 **The Guardian Open Platform**만 채택하고 모든 화면·출처 시트에 출처와 원문 링크 필수 노출 |
| **외신 오역·배경지식 누락** | 영문 외신 직역 시 한국 독자가 맥락을 이해하기 어려움 | Spring AI 대본 프롬프트에 **의역 + 해외 용어 쉬운 풀이** 규칙을 명시하고, 시청 중 AI 챗봇으로 즉석 배경 질문 지원 |
| **단기 일정(9 영업일) 압박** | 외부 API 키 발급 지연이나 장애로 프론트 개발 일정 연쇄 지연 | **H2 + 시드 데이터 + 로컬 폴백**을 12/15 선행 완성해 백·프론트 병렬 개발, 주말(`12/12~13`, `12/19~20`) 버퍼 활용 |
