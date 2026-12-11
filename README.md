# 뉴스툰 (NewsToon)

국내 정책뉴스와 해외 기사를 한국어 4컷 만화로 풀어 보여주는 포트폴리오 프로젝트입니다.

## 저장소 구조

| 경로 | 초기 구성 |
| --- | --- |
| [frontend/](frontend/) | Vue 진입점, 서비스 이름을 표시하는 화면, Vite·pnpm 설정 |
| [backend/](backend/) | Spring Boot 진입점, 로컬 H2 설정, Maven Wrapper |
| [docs/](docs/) | 기획 문서와 개발 워크플로 |

두 앱은 각 폴더에서 개별 실행하고 빌드합니다. GitLab CI에서도 프론트엔드 빌드와 백엔드 검증을 별도 작업으로 실행합니다.

## 기술 스택

| 영역 | 구성 |
| --- | --- |
| 백엔드 | Java 21, Spring Boot 4.1.3, Maven Wrapper 3.9.16 |
| 수집·데이터 기반 | Spring Batch 6.0.6(JDBC), MyBatis 4.1.0, 로컬 H2 |
| 프론트엔드 | Vue 3.5, Vite 8, JavaScript, Node.js 24, pnpm 11 |
| 기능 구현에 사용할 구성 | MySQL, Spring AI 2.0.x, Spring Security(JWT), Axios, Vue Router, Pinia |

Spring AI 2.0.x가 지원하는 Spring Boot 4.1 계열을 사용합니다. Spring Batch 버전은 Spring Boot가 관리합니다.

## 로컬 실행

Java 21과 Node.js 24, pnpm 11이 필요합니다. Windows PowerShell에서 백엔드와 프론트엔드를 각각 실행합니다.

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

```powershell
cd frontend
pnpm install --frozen-lockfile
pnpm dev
```

Vue 개발 화면은 `http://127.0.0.1:5173`에서 열 수 있습니다. Spring Boot는 `127.0.0.1:8080`에서 시작합니다.

```powershell
# 백엔드 검증 및 패키징
.\mvnw.cmd verify

# 프론트엔드 배포 빌드 (frontend 폴더)
pnpm build
```

백엔드에는 실행 진입점과 로컬 H2 설정이, 프론트엔드에는 서비스 이름을 표시하는 화면이 있습니다. 배치 실행과 메타데이터 테이블 초기화는 기능 구현 이슈에서 설정합니다.

## 협업

이슈 번호로 시작하는 브랜치에서 작업하고 `main` 대상 MR로 검토합니다. GitLab CI는 MR 규칙, 백엔드, 프론트엔드를 검증합니다. [개발 워크플로와 GitLab 초기 설정](docs/development-workflow.md)

## 기획 점검

- **국내·해외 모두 필수**입니다. 국내는 정책브리핑 API, 해외는 Global Voices RSS를 사용합니다.
- 국내 기사는 `NewsItemId`와 `ModifyId`, 해외 기사는 RSS `guid`와 원문 링크로 구분합니다. 국내 수정본은 재생성 대상으로 처리합니다.
- 공공누리 제1유형과 CC BY 적용 여부를 기사별로 확인합니다. 해외 제휴 전재물은 생성 대상에서 제외하고, 원문·작성자·라이선스·재구성 여부를 표시합니다.
- 두 공급원에서 실제로 받은 기사 한 건씩이 출처와 함께 4컷으로 표시되고, 배치를 다시 돌려도 중복 등록이 없어야 MVP로 봅니다.

기사 수집 Job, 4컷 생성, 인증 및 서비스 피드는 기획 문서에 명세되어 있습니다.

[4컷 생성 규격과 캐릭터 프리셋](docs/comic-generation/README.md)

[통합 기획서](docs/NEWSTOON_기획서.md) · [WBS](docs/WBS.md) · [간트 차트](docs/GANTT_CHART.md) · [유스케이스](docs/USE_CASE.md)
