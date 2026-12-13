# 뉴스툰 (NewsToon) 개발 WBS (Work Breakdown Structure)

* **프로젝트명:** 뉴스툰 (NewsToon) — AI 기반 4컷 만화 릴스 뉴스 플랫폼
* **개발 기간:** **2026-12-11 (금) ~ 2026-12-23 (수)** (총 13일 / 평일 9 영업일, 주말은 버퍼)
* **기술 스택** — Java 21 · Maven Wrapper 3.9.16 · Spring Boot 4.1.3 · Spring Batch 6.0.6 · MyBatis 4.1.0 · 로컬 H2 / 운영 MySQL · Vue 3 · Vite 8 · Node.js 24 · pnpm 11. 인증은 Spring Security(JWT), AI 연동은 Spring AI 2.0.x, 화면 확장은 Vue Router·Pinia를 사용한다.
* **기준 문서:** [NEWSTOON_기획서.md](./NEWSTOON_기획서.md) (MoSCoW Must + Should 범위 중심)
* **연계 문서:** [GANTT_CHART.md](./GANTT_CHART.md) · [USE_CASE.md](./USE_CASE.md)

---

## 1. WBS 계층 구조 요약 (Level 1 ~ Level 2)

```text
뉴스툰 (NewsToon) 개발 프로젝트 (12/11 ~ 12/23)
├── 1.0 기획 및 설계 (12/11 ~ 12/14)
│   ├── 1.1 요구사항 정의 및 범위 확정 (MoSCoW · 유스케이스)
│   ├── 1.2 국내 정책 API·Global Voices RSS 검증 및 AI API 연동 준비
│   ├── 1.3 DB(ERD) 및 REST API 명세 설계
│   └── 1.4 화면 설계(UI/UX) 및 STS·Vue 개발 환경 초기 세팅
├── 2.0 백엔드 핵심 개발 (12/15 ~ 12/18)
│   ├── 2.1 공통 인프라 및 DB 스키마/MyBatis·시드 세팅
│   ├── 2.2 회원 인증·인가 (Spring Security + JWT)
│   ├── 2.3 뉴스툰 피드·상세·인터랙션 API
│   ├── 2.4 문맥 기반 AI 챗봇 API (Spring AI + 폴백)
│   ├── 2.5 국내 정책 API·Global Voices RSS 필수 수집과 뉴스툰 생성 배치
│   └── 2.6 사용자 지정 캐릭터·화풍 리믹스 생성 및 캐싱 API
├── 3.0 프론트엔드 개발 (12/16 ~ 12/21)
│   ├── 3.1 Vue 3 프로젝트 구조·라우터·Pinia·Axios 세팅
│   ├── 3.2 홈(에디토리얼 피드) 및 카테고리 필터 화면
│   ├── 3.3 전용 릴스 뷰어 (/reels) 및 4컷 자동 플레이어
│   ├── 3.4 인터랙션 및 바텀 시트 (댓글·AI 챗봇·공공누리 출처)
│   └── 3.5 로그인·회원가입 및 저장함(마이페이지)
├── 4.0 통합 테스트 및 품질 검증 (12/22)
│   ├── 4.1 백엔드 단위·통합 테스트 (Auth/Feed/Chat/Batch)
│   ├── 4.2 프론트엔드 단위 테스트 및 E2E 연동 검증
│   └── 4.3 반응형·접근성·배치 예외 복구(Retry/Skip) 점검
└── 5.0 배포 및 프로젝트 마무리 (12/23)
    ├── 5.1 MySQL 프로파일 전환 및 실 API 키 점검
    ├── 5.2 빌드·배포 및 최종 스모크 테스트
    └── 5.3 최종 산출물 및 발표 자료 정리
```

---

## 2. 상세 WBS 테이블 (Level 1 ~ Level 3)

| WBS ID | 대분류 (L1) | 중분류 (L2) | 세부 작업 (L3) | 영역 | 우선순위 | 선행 작업 | 시작일 | 종료일 | 산출물 |
| :--- | :--- | :--- | :--- | :---: | :---: | :---: | :---: | :---: | :--- |
| **1.1.1** | 1.0 기획·설계 | 1.1 요구사항 정의 | 서비스 컨셉·타겟·문제 정의 및 기능 범위(MoSCoW) 확정 | PM/전원 | M | - | 12/11 | 12/11 | 프로젝트 기획서 (`NEWSTOON_기획서.md`) |
| **1.1.2** | 1.0 기획·설계 | 1.1 요구사항 정의 | 유스케이스 다이어그램 및 유스케이스 명세서 작성 | PM/전원 | M | 1.1.1 | 12/11 | 12/11 | 유스케이스 명세서 (`USE_CASE.md`) |
| **1.2.1** | 1.0 기획·설계 | 1.2 외부 API 준비 | 정책브리핑 API 인증, Global Voices 공개 RSS 본문·CC BY 이용 조건 확인, AI API 연동 준비 | BE | M | 1.1.1 | 12/11 | 12/11 | 국내 API 및 Global Voices RSS 응답 샘플 |
| **1.3.1** | 1.0 기획·설계 | 1.3 아키텍처·설계 | ERD 설계 (`users`, `article`, `newstoon`, `newstoon_cut`, `user_like`, `user_bookmark`, `comment`) | BE | M | 1.1.2 | 12/14 | 12/14 | ERD 및 [로컬 DDL](../backend/src/main/resources/db/schema-h2.sql) |
| **1.3.2** | 1.0 기획·설계 | 1.3 아키텍처·설계 | REST API 명세서 작성 (Auth, Toon, Interaction, Chat, Batch) | BE/FE | M | 1.3.1 | 12/14 | 12/14 | API 명세서 |
| **1.4.1** | 1.0 기획·설계 | 1.4 UI/환경 세팅 | 화면 설계(홈·릴스·저장함·인증) 및 디자인 토큰 정의 | FE | M | 1.1.2 | 12/14 | 12/14 | 화면 설계서, `tokens.css` |
| **1.4.2** | 1.0 기획·설계 | 1.4 UI/환경 세팅 | Git 저장소, STS Maven(Java 21) 백엔드 및 Vite Vue 3 프론트 초기 세팅 | BE/FE | M | 1.3.1 | 12/14 | 12/14 | `pom.xml`, `package.json`, 초기 구조 |
| **2.1.1** | 2.0 백엔드 개발 | 2.1 공통 인프라 | H2(로컬)/MySQL 프로파일 분리, MyBatis 설정, 전역 예외·CORS·정적 리소스 매핑 | BE | M | 1.4.2 | 12/15 | 12/15 | `application*.yml`, `WebConfig`, `GlobalExceptionHandler` |
| **2.1.2** | 2.0 백엔드 개발 | 2.1 공통 인프라 | 초기 샘플 뉴스툰 4편(국내 정책뉴스·Global Voices 포함, 총 16컷) 시드 데이터 및 테스트 계정 구성 | BE | M | 2.1.1 | 12/15 | 12/15 | `data.sql`, `DemoUserSeeder` |
| **2.2.1** | 2.0 백엔드 개발 | 2.2 회원 인증·인가 | Spring Security Stateless 설정, `JwtProvider` 및 `JwtAuthenticationFilter` 구현 | BE | M | 2.1.1 | 12/15 | 12/15 | `SecurityConfig`, JWT 필터 |
| **2.2.2** | 2.0 백엔드 개발 | 2.2 회원 인증·인가 | 회원가입(중복 검증·BCrypt), 로그인(JWT 발급), 내 정보 조회(`/api/auth/me`) API | BE | M | 2.2.1 | 12/15 | 12/16 | `AuthController`, `UserService`, `UserMapper.xml` |
| **2.3.1** | 2.0 백엔드 개발 | 2.3 피드·인터랙션 | [피드 목록(대표 이미지·카테고리·페이징) 및 단건 상세(네 컷·자막·출처) API](api/README.md). 시청 집계는 2차 통계의 별도 이벤트로 처리 | BE | M | 2.1.2 | 12/16 | 12/16 | `NewsToonController`, `NewsToonMapper.xml` |
| **2.3.2** | 2.0 백엔드 개발 | 2.3 피드·인터랙션 | 좋아요 토글, 북마크 토글·내 저장함 조회, 한 줄 댓글 조회/등록/본인 삭제 API | BE | S | 2.3.1 | 12/16 | 12/16 | 인터랙션·댓글 API 및 검증 로직 |
| **2.4.1** | 2.0 백엔드 개발 | 2.4 AI 챗봇 | 뉴스툰 요약·컷 대본 기반 System Prompt 구성, Spring AI `ChatClient` 및 로컬 폴백 구현 | BE/AI | S | 2.3.1 | 12/17 | 12/17 | `ChatService`, `ChatController` |
| **2.5.1** | 2.0 백엔드 개발 | 2.5 뉴스툰 배치 | **국내 정책브리핑 API·해외 Global Voices RSS 필수 수집 Reader**, 본문·작성자·라이선스 매핑, 기사 키와 수정 차수 처리 | BE | M | 2.3.1 | 12/17 | 12/17 | `PublicNewsClient`, `GlobalVoicesFeedClient` |
| **2.5.2** | 2.0 백엔드 개발 | 2.5 뉴스툰 배치 | Spring AI 2단계 Processor (Global Voices 영문 기사 한국어 재구성 및 이용 조건 확인 포함 4컷 JSON 대본 + 컷 이미지 생성·저장) | BE/AI | M | 2.5.1 | 12/17 | 12/18 | `NewsToonItemProcessor` |
| **2.5.3** | 2.0 백엔드 개발 | 2.5 뉴스툰 배치 | `NewsToonCreateJob` 구성 (MyBatis Writer, Retry/Skip 예외 복구, `ROLE_ADMIN` 수동 트리거) | BE | M/S | 2.5.2 | 12/18 | 12/18 | `NewsToonBatchConfig`, `BatchController` |
| **2.6.1** | 2.0 백엔드 개발 | 2.6 캐릭터 커스텀 | `StylePromptMapper`(저작권 안전 Style DNA 변환), 프리셋 조회 및 `(toon_id, style_key)` 리믹스 생성·캐싱 API | BE/AI | S | 2.5.2 | 12/18 | 12/18 | `StyleController`, `VariantService`, `StylePromptMapper` |
| **3.1.1** | 3.0 프론트엔드 | 3.1 공통 기반 | Vue Router, Pinia(`auth`, `feed`), Axios JWT 인터셉터, Vite `/api`·`/images` 프록시 | FE | M | 1.4.2 | 12/16 | 12/16 | `router`, `stores`, `api/client.js`, `vite.config.js` |
| **3.2.1** | 3.0 프론트엔드 | 3.2 홈·내비게이션 | 상단 공통 메뉴(`홈`·`릴스`·`저장함`·`로그인`), 에디토리얼 홈 히어로·국내/해외(`GLOBAL`) 카테고리 필터·목록 | FE | M | 3.1.1 | 12/17 | 12/17 | `AppNav.vue`, `HomeView.vue` |
| **3.3.1** | 3.0 프론트엔드 | 3.3 전용 릴스 뷰어 | 세로 Scroll Snap 릴스 뷰어(`/reels`), IntersectionObserver로 활성 기사 감지 및 상세 조회 | FE | M | 3.1.1 | 12/18 | 12/18 | `ReelsView.vue` |
| **3.3.2** | 3.0 프론트엔드 | 3.3 전용 릴스 뷰어 | 4컷 자동 전환(`useCutPlayer`), 대화형 말풍선 오버레이, 4컷 한눈에(2×2) 전환 및 Ken Burns 모션 | FE | M/S | 3.3.1 | 12/18 | 12/21 | `ReelsSlide.vue`, `ComicGrid.vue`, `useCutPlayer.js` |
| **3.4.1** | 3.0 프론트엔드 | 3.4 인터랙션·시트 | 캐릭터·화풍 선택 패널(프리셋+직접 입력), 우측 액션 레일, 댓글·AI 챗봇·출처 바텀 시트 | FE | S | 3.3.2 | 12/21 | 12/21 | `StylePicker.vue`, `ContextSheet.vue` |
| **3.5.1** | 3.0 프론트엔드 | 3.5 인증·마이페이지 | 로그인/회원가입 화면, 토큰 유지/로그아웃, 북마크 저장함(`/bookmarks`) 구현 | FE | M/S | 3.1.1 | 12/21 | 12/21 | `AuthView.vue`, `BookmarksView.vue` |
| **4.1.1** | 4.0 통합·검증 | 4.1 백엔드 검증 | JUnit5 + MockMvc 통합 테스트 (인증/권한, 피드/인터랙션, 챗봇, 국내·해외 실수집·정정 재생성·재실행 중복 방지·Retry/Skip) | BE/QA | M | 2.5.3 | 12/22 | 12/22 | `*Test.java` (8개 시나리오 통과) |
| **4.2.1** | 4.0 통합·검증 | 4.2 프론트·E2E 검증 | Vitest 단위 테스트(`useCutPlayer`), 프론트-백 실시간 API/이미지 프록시 E2E 점검 | FE/QA | M | 3.5.1 | 12/22 | 12/22 | `useCutPlayer.spec.js`, E2E 체크리스트 |
| **4.3.1** | 4.0 통합·검증 | 4.3 UI·접근성 점검 | 데스크톱(1280/1440/1920)·모바일(375) 반응형, `:focus-visible`, `prefers-reduced-motion`, 출처 표기 검증 | FE/QA | M | 4.2.1 | 12/22 | 12/22 | UI/접근성 검증 리포트 |
| **5.1.1** | 5.0 배포·마무리 | 5.1 운영 환경 구성 | MySQL 스키마 반영, 실 API 키(`application-local.yml`/환경변수) 연동 점검 | BE | M | 4.1.1 | 12/23 | 12/23 | 운영 프로파일 점검표 |
| **5.2.1** | 5.0 배포·마무리 | 5.2 빌드 및 배포 | 백엔드 JAR 패키징, 프론트 Vite 프로덕션 빌드, 최종 스모크 테스트 | BE/FE | M | 5.1.1, 4.3.1 | 12/23 | 12/23 | 실행 패키지 / 배포 확인 |
| **5.3.1** | 5.0 배포·마무리 | 5.3 최종 산출물 | README·WBS·간트·유스케이스·시연 시나리오 및 최종 발표 자료 마무리 | PM/전원 | M | 5.2.1 | 12/23 | 12/23 | 최종 발표 자료 및 문서 일체 |

---

## 3. 단계별 마일스톤 요약

| 단계 (Level 1) | 기간 | 세부 작업 수 | 핵심 마일스톤 |
| :--- | :---: | :---: | :--- |
| **1.0 기획 및 설계** | 12/11 (금) ~ 12/14 (월) | 7건 | **M1 (12/14):** 설계 동결 및 STS·Vue 초기 환경 완료 |
| **2.0 백엔드 핵심 개발** | 12/15 (화) ~ 12/18 (금) | 11건 | **M2 (12/18):** 국내·해외 필수 배치 및 핵심 REST API 완료 |
| **3.0 프론트엔드 개발** | 12/16 (수) ~ 12/21 (월) | 6건 | **M3 (12/21):** 홈·릴스/4컷판·캐릭터 선택·시트·인증 연동 완료 |
| **4.0 통합 테스트 및 검증** | 12/22 (화) | 3건 | **M4 (12/22):** 테스트 전수 통과 및 반응형/결함 수정 완료 |
| **5.0 배포 및 마무리** | 12/23 (수) | 3건 | **M5 (12/23):** 최종 빌드·배포 및 발표 준비 완료 |
| **합계** | **12/11 ~ 12/23 (9 영업일)** | **30건** | *(12/12~13, 12/19~20 주말은 일정 버퍼)* |
