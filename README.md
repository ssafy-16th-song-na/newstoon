# 뉴스툰 · NewsToon

국내외 기사를 한국어 4컷 만화로 읽고, 궁금한 장면에서 기사 근거를 확인하는 서비스입니다.

## 로컬 실행

JDK 21과 Node.js 24, pnpm 11을 사용합니다. `JAVA_HOME`은 JDK 폴더로 지정하세요. 기본 DB는 파일형 H2입니다. 개발과 시연은 키 없이 시작할 수 있습니다.

| 목적 | 실행 위치와 명령 | 데이터 |
| --- | --- | --- |
| [독자와 관리자 시연](#시연-환경-한-번에-준비하기) | 저장소 루트에서 `node demo.mjs setup <자료 경로>` | 시연용 H2와 계정, 외부 호출 차단 |
| [기사 11편으로 개발](#팀-테스트-데이터-11편) | 루트에서 `node scripts/seed.mjs setup` 후 [두 서버 실행](#개발-서버-개별-실행) | 개발용 H2에 기사와 이미지 등록 |
| 프론트 화면만 확인 | `frontend/`에서 `pnpm dev:feed` | 3000 포트에서 예시 피드와 임시 계정 사용 |
| 관리자 배치 화면만 확인 | `frontend/`에서 `pnpm demo:batch` | [3220 포트](http://127.0.0.1:3220/admin/batch)에서 성공·실패·재실행을 고정 응답으로 재현 |

프론트만 실행할 때도 먼저 `frontend/`에서 `pnpm install --frozen-lockfile`을 실행하세요. 자료가 없다면 화면 확인부터 시작할 수 있습니다.

## 시연 환경 한 번에 준비하기

3000과 8080 포트를 비우고 저장소 루트에서 실행합니다. 두 묶음 중 **하나**를 선택하세요.

| 자료 | 입력 경로 | 복원 내용 |
| --- | --- | --- |
| 팀 이미지 11편 (GL-ISSUE-070 적용 후) | `../NewsToon-Images-11.zip` 그대로 | 국내 5편, 해외 6편, 원화 44장, 추가 화풍 21세트 84장, 추천 질문 24건 |
| 시연 20편 (GL-ISSUE-065) | `newstoon-demo-20-variants.zip`을 풀어 `seed/`와 `variants/`가 함께 있는 폴더 | 정책브리핑 19편, Global Voices 1편, 원화 80장, 화풍 9세트 36장, 근거 문서 40건·문단 61개, 추천 질문 60건 |

```powershell
# 20편 자료 기준. 11편은 setup의 경로를 "../NewsToon-Images-11.zip"으로 바꿉니다.
node demo.mjs setup "C:/NewsToon/demo-assets"
node demo.mjs start
```

1. 첫 빌드는 인터넷이 필요할 수 있습니다. Maven·pnpm 의존성이 모두 있으면 `setup` 끝에 `--offline`을 붙입니다.
2. 첫 준비 때 `reader@example.org`와 `admin@example.org`의 시연 암호를 각각 입력하세요. 8자 이상, UTF-8 72바이트 이하입니다. 콘솔 입력이 어렵다면 현재 세션의 `DEMO_READER_PASSWORD`와 `DEMO_ADMIN_PASSWORD`를 사용하고 준비 직후 지웁니다.
3. `MOCK 준비 완료`가 뜨면 [릴스](http://127.0.0.1:3000/reels)에서 첫 컷을 열고 모아보기, 질문과 인용, 마지막 장의 원문 링크를 확인합니다. 화풍은 준비된 기사에서 전환하세요.
4. [관리자 로그인](http://127.0.0.1:3000/admin/batch)에서 회원 관리와 공지사항을 확인합니다. GL-ISSUE-070 적용 후 [공지·읽음 시연](docs/api/notices.md)은 공개 4건, 초안 1건, 독자 배지 3건으로 시작합니다. 가상 시청 통계는 GL-ISSUE-068에서 별도로 준비합니다.
5. 관리자 배치를 **MOCK**으로 실행해 단계별 이력을 확인합니다. 내장 샘플로 처리하고 공개 피드는 유지합니다. GL-ISSUE-067의 실제 GMS 게시 검증은 별도입니다.

첫 터미널을 열어 두고 다른 터미널에서 저장소 루트로 이동합니다.

```powershell
node demo.mjs check
node demo.mjs stop
```

`check`는 프론트 연결, 기사와 이미지, 질문과 인용을 확인합니다. 자료 원본을 유지하세요. 다시 시연할 때는 `start`만 실행합니다.

### 복구

- 자료를 교체하거나 처음 상태로 돌아가려면 종료 후 `node demo.mjs reset`을 실행하고 다시 준비합니다. 전용 폴더 `data/newstoon-demo/`는 `data/newstoon-demo.backup-<고유 ID>`로 이동합니다. 백업에는 계정 해시가 포함되므로 공유하지 마세요.
- H2를 사용 중인 도구를 닫고 포트와 ZIP 경로를 확인하세요. 비정상 종료 후에는 준비 작업과 서버가 모두 종료되고 두 포트가 비었을 때만 `data/.newstoon-demo.lock`을 다른 이름으로 옮깁니다.

## 팀 테스트 데이터 11편

기사, 대사, 출처와 근거는 [팀 자료 목록](fixtures/team/manifest.json)에 들어 있습니다. 이미지 128장은 별도로 받은 `NewsToon-Images-11.zip`을 사용합니다. 압축을 풀지 말고 저장소 폴더와 같은 상위 폴더에 두세요. GMS 키나 별도 계정은 필요 없습니다.

1. **백엔드와 해당 H2 파일을 연 도구를 종료**합니다. 기존 데이터가 있으면 DB와 업로드 폴더를 함께 백업하세요.
2. 저장소 루트에서 등록합니다. 처음 실행할 때 Maven 의존성을 받습니다. 캐시가 준비됐다면 `--offline`을 붙일 수 있습니다.

```sh
node scripts/seed.mjs setup
```

3. [일반 개발 서버](#개발-서버-개별-실행)를 실행합니다. 프론트는 `pnpm dev`를 사용합니다. `dev:feed`는 모의 데이터만 표시합니다.
4. 저장소 루트의 다른 터미널에서 아래 명령으로 API 응답과 실제 파일의 SHA-256을 비교합니다.

```sh
node scripts/seed.mjs verify
```

- **경로**가 다르면 `node scripts/seed.mjs setup "D:/assets/NewsToon-Images-11.zip"`처럼 지정하세요. 기존 `NewsToon-Team-v3.zip`도 같은 명령으로 JPEG만 읽습니다. 구버전의 SQL, 패치, 별도 서버는 사용하지 않습니다.
- **개발 DB** 기본값은 `backend/data/newstoon.mv.db`, 이미지 위치는 `backend/uploads/images/toons/<UUID>/01.jpg`부터 `04.jpg`까지입니다. 사용자 지정 경로는 `backend/application-local.yml` 또는 환경 변수에 `NEWSTOON_DB_PATH`(확장자 제외)와 `NEWSTOON_UPLOAD_ROOT`를 함께 지정하세요. 등록과 서버 실행에 같은 설정을 사용합니다. 상대 경로의 기준은 `backend/`입니다.
- **재등록**할 때는 서버를 끄고 `node scripts/seed.mjs sync`를 실행하세요. 두 등록 명령 모두 출처와 기사 키로 기존 데이터를 확인하고 누락된 기사·화풍·근거를 추가합니다. 원문이나 이미지가 충돌하면 해당 실행에서 추가한 데이터와 파일을 되돌립니다. 계정과 활동 기록은 초기화하지 않습니다.
- **검증**은 기본 8080에서 팀 기사 11편, 기본 44컷과 추가 화풍 84컷, 추천 질문 24건을 대조합니다. 다른 로컬 포트는 `verify --port 3200`처럼 지정하세요.
- **답변과 인용 문단**까지 검사할 때는 외부 채팅을 끈 백엔드에 직접 `node scripts/seed.mjs verify --local-chat`을 실행하세요. 추천 질문 응답에서 로컬 모드를 확인할 수 없으면 질문을 전송하지 않고 중단합니다.

## 개발 서버 개별 실행

저장소 루트에서 터미널 두 개를 엽니다. 개발 서버는 시연 DB를 사용하지 않습니다. 공개 기사를 등록하기 전에는 피드가 비어 있습니다.

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

```powershell
cd frontend
pnpm install --frozen-lockfile
pnpm dev
```

기본 개발 서버 주소는 Vue·Express가 `http://127.0.0.1:3000`, Spring Boot가 `http://127.0.0.1:8080`입니다.

[홈](http://127.0.0.1:3000)에서 회원가입 후 로그인하세요. 개발용 관리자가 필요하면 백엔드 시작 전에 환경 변수 `NEWSTOON_ADMIN_EMAIL`과 `NEWSTOON_ADMIN_PASSWORD`를 함께 설정합니다. 별칭은 `NEWSTOON_ADMIN_NICKNAME`으로 지정할 수 있습니다. 기존 계정을 승격하지 않습니다. 종료는 각 터미널에서 Ctrl+C를 누르세요.

## 문서 찾기

| 찾는 내용 | 문서 |
| --- | --- |
| 기능과 구현 상태 | [기획서](docs/NEWSTOON_기획서.md) · [유스케이스](docs/USE_CASE.md) · [초기 일정](docs/WBS.md) |
| 기사와 이미지 복원 | [자료 등록과 검증](docs/seed-import.md) · [화풍](docs/api/variants.md) |
| 독자 기능 | [피드·상세](docs/api/README.md) · [좋아요·저장·댓글](docs/api/reactions.md) · [기사 문답과 근거](docs/api/rag/README.md) |
| 운영 기능 | [인증·회원](docs/api/auth.md) · [공지](docs/api/notices.md) · [시청 통계](docs/api/statistics/README.md) · [배치 콘솔과 API](docs/api/admin-console.md) |
| 생성과 비용 | [생성 규격과 프롬프트](docs/comic-generation/README.md) · [수집과 배치](docs/news-toon-batch.md) · [키 설정과 GMS 호환성](docs/gms-compatibility.md) · [사용량](docs/ai-usage.md) |
| 협업과 테스트 | [브랜치·MR·CI 절차](docs/development-workflow.md) · 백엔드 `backend/ → .\mvnw.cmd verify` · 프론트 `frontend/ → pnpm test`, `pnpm build` |
