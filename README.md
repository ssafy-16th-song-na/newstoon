# 뉴스툰 (NewsToon)

국내 정책뉴스와 해외 기사를 한국어 4컷 만화로 풀어 보여주는 포트폴리오 프로젝트입니다.

[로컬 시연 계획](docs/NEWSTOON_기획서.md)에서는 사전 제작한 국내외 뉴스툰을 피드에 등록하고, 관리자 요청으로 기사 한 건을 생성하는 배치를 검증합니다. 개발·CI는 키 없는 MOCK을 기본으로 설계합니다.

## 저장소 구조

| 경로 | 구성 |
| --- | --- |
| [frontend/](frontend/) | Vue 홈·릴스·관리자 화면, Express 개발 서버, 피드 모의 응답 |
| [backend/](backend/) | Spring Boot, MyBatis 매퍼, 로컬 H2 또는 PostgreSQL 17, Maven Wrapper |
| [docs/](docs/) | 기획 문서, [피드·상세·출처 API 계약과 응답 예시](docs/api/README.md), 개발 워크플로 |

두 앱은 각 폴더에서 개별 실행하고 빌드합니다. GitLab CI에서도 프론트엔드 빌드와 백엔드 검증을 별도 작업으로 실행합니다.

## 기술 스택

| 영역 | 구성 |
| --- | --- |
| 백엔드 | Java 21, Spring Boot 4.1.3, Spring Security(JWT), Maven Wrapper 3.9.16 |
| 수집·데이터 기반 | Spring Batch 6.0.6(JDBC), MyBatis 4.1.0, 로컬 H2, Spring AI 2.0.1 |
| 프론트엔드 | Vue 3.5, Vite 8, JavaScript, Node.js 24, pnpm 11 |

Spring AI 2.0.x가 지원하는 Spring Boot 4.1 계열을 사용합니다. Spring Batch 버전은 Spring Boot가 관리합니다.

## 로컬 실행

JDK 21과 Node.js 24, pnpm 11을 준비하고 `JAVA_HOME`을 JDK 21 폴더로 지정하세요. 기본 실행에는 로컬 H2 파일 DB를 사용합니다. 별도 DB 서버나 외부 API 키는 필요하지 않습니다.

| 목적 | 실행 위치와 명령 | 확인할 화면 |
| --- | --- | --- |
| 서버와 연결해 개발 | [개발 서버 개별 실행](#개발-서버-개별-실행) | [홈](http://127.0.0.1:3000/home)과 [릴스](http://127.0.0.1:3000/reels)에서 등록한 공개 기사 조회 |
| 프론트만 확인 | `frontend/`에서 `pnpm install --frozen-lockfile` 후 `pnpm dev:feed` | 예시 기사 5편과 서버를 종료하면 사라지는 임시 계정 |
| 관리자 배치 화면만 확인 | `frontend/`에서 의존성 설치 후 `pnpm demo:batch` | [모의 배치 화면](http://127.0.0.1:3220/admin/batch)에서 외부 호출과 실제 게시 없이 상태 변화 확인 |
| 팀 테스트 데이터 11편 등록 | [이미지 ZIP으로 등록](#팀-테스트-데이터-11편) | 개발 서버에서 국내 5편, 해외 6편과 추가 화풍 21세트 확인 |
| 계정이 있는 20편 시연 | [newstoon-demo-20-variants.zip 사용](#시연-환경-한-번에-준비하기) | 시연 전용 독자·관리자 계정으로 기사와 배치 확인 |

### PostgreSQL 사용과 연결 확인

기본 `local` 프로필은 H2를 사용합니다. EC2 안에서 실행하는 `postgres` 프로필은 `127.0.0.1:5432/newstoon`과 `/etc/newstoon/postgres_password`를 사용하고 시작할 때 서비스 및 배치 테이블을 초기화합니다. 데이터와 업로드는 자동 이전되지 않습니다. 배치 복구가 실행되므로 같은 DB에 쓰기 서버를 동시에 여러 대 띄우지 마세요.

PC에서 **EC2 PostgreSQL의 8080 포트**에 연결하려면 승인된 로컬 인증 파일과 신뢰할 수 있는 경로로 확인한 서버 인증서가 필요합니다. 비밀번호 파일의 기본 위치는 `~/.newstoon/postgres_password`입니다. 별도 디렉터리를 쓰려면 `NEWSTOON_PG_SECRET_DIR`에 폴더 경로를 지정하세요. 인증 파일은 저장소 밖에서 관리합니다. DB 포트와 로컬 웹 서버의 HTTP 포트는 별개입니다.

**팀 개발 환경 최초 설정** 시 승인된 DB 비밀번호 파일과 검증한 서버 인증서를 각각 `~/.newstoon/postgres_password`와 `~/.newstoon/server.crt`에 둡니다. 저장소 루트에서 [팀용 YAML](backend/config/application-pg-remote.example.yml)을 한 번 복사합니다. 이 설정에는 EC2 DB 주소와 공개 이미지 원본 주소가 들어 있습니다. 개인 설정은 Git과 실행 JAR에서 제외됩니다.

```powershell
if (!(Test-Path backend/config/application-pg-remote.yml)) {
    Copy-Item backend/config/application-pg-remote.example.yml backend/config/application-pg-remote.yml
}
```

기존 설정이 있다면 예시의 `NEWSTOON_MEDIA_ORIGIN`만 반영합니다. 인증서를 다른 경로에 두었다면 `NEWSTOON_PG_SSL_CERT`를 수정하세요. 호스트가 바뀌면 새 인증서와 일치하는 DB 주소 및 공개 HTTPS 주소를 확인합니다.

`backend/`에서 `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=postgres,pg-remote"`를 실행합니다. IntelliJ에서는 작업 디렉터리를 `backend/`로 지정하고 활성 프로필을 `postgres,pg-remote`로 선택합니다. 프로그램 인수의 JDBC URL은 제거해야 설정 파일이 적용됩니다.

이 프로필은 기존 스키마에 읽기·쓰기로 연결합니다. 서버 시작 시 스키마를 초기화하거나 다른 서버의 배치를 복구하지 않습니다. DB에는 [PostgreSQL 스키마](backend/src/main/resources/db/schema-postgresql.sql)의 `view_event.sub_micro_nanos` 열까지 준비되어 있어야 합니다. H2로 돌아가려면 `local` 프로필로 재시작하세요.

이미지는 [EC2의 공개 이미지 API](deploy/media/README.md)에서 읽습니다. 이 모드에서는 PC의 이미지 게시가 차단됩니다. 배치 생성과 팀 자료 등록은 서버 담당자가 진행합니다. 원본 주소를 생략하면 PC의 `NEWSTOON_UPLOAD_ROOT`를 사용하므로 파일이 없는 기사는 피드에서 제외됩니다.

**읽기 전용 연결 확인**은 `backend/`에서 다음 PowerShell 명령을 실행하세요. 테스트는 위 개인 설정을 자동으로 읽지 않으므로 같은 호스트와 인증서 경로를 지정합니다.

```powershell
$env:NEWSTOON_PG_HOST = 'db.example.org'
$env:NEWSTOON_PG_SSL_CERT = "$HOME\.newstoon\server.crt"
.\mvnw.cmd "-Dtest=PostgresConnectionIT" test
```

이 검사는 기본 테스트에서 제외됩니다. `postgres,pg-check`로 Spring 데이터 소스만 띄워 서버 인증서와 호스트, TLS, SCRAM 채널 바인딩, 읽기 전용 세션과 `SELECT 1`을 확인합니다. 웹 서버와 배치, 스키마 초기화는 실행하지 않습니다.

### 팀 테스트 데이터 11편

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

### 시연 환경 한 번에 준비하기

별도로 전달받은 `newstoon-demo-20-variants.zip`(#65)을 저장소 밖의 빈 폴더에 푼다. 아래 예시의 경로는 `seed`와 `variants`가 함께 있는 폴더로 바꾼다. 기존 개발 서버를 종료하고 **저장소 최상위 폴더**에서 실행한다.

```powershell
node demo.mjs setup "C:\NewsToon\demo-assets"
node demo.mjs start
```

- 첫 준비에서 Maven Wrapper와 pnpm으로 빌드한다. 초기 의존성 다운로드에는 인터넷이 필요할 수 있다. Wrapper, 패키지 관리자와 의존성을 미리 받아 둔 PC에서는 `setup` 명령 끝에 `--offline`을 붙일 수 있다.
- 최초 등록 때 콘솔에 시연 전용 비밀번호 두 개를 입력한다. 독자는 `reader@example.org`, 관리자는 `admin@example.org`다. 각각 8자 이상, UTF-8 72바이트 이하로 정한다. 관리자는 시연 DB의 회원·공지·배치에 접근할 수 있다. 기존 계정의 권한과 암호는 바꾸지 않는다.
- 입력 콘솔이 없는 환경에서는 실행 세션의 `DEMO_READER_PASSWORD`, `DEMO_ADMIN_PASSWORD`를 최초 준비에만 사용하고 지운다. 암호와 키를 저장소, 명령 인수, 로그에 남기지 않는다. 자료는 [기존 등록 규격](docs/api/variants.md)에 맞추며 외부 폴더의 스크립트는 실행하지 않는다.
- `MOCK 준비 완료`가 나오면 [릴스](http://127.0.0.1:3000/reels)에서 **라자브 → 화풍 변경 → 3컷**을 확인한다. [관리자 로그인](http://127.0.0.1:3000/admin/batch)에서 **회원 관리**와 **배치처리 현황**을 연다. 이 실행에서는 시스템 글꼴을 쓰며 GMS와 로컬 생성을 끈다. MOCK 배치는 내장 기사만 사용하므로 API 키가 필요 없다.

`start` 터미널을 열어 두고 같은 저장소에서 새 터미널을 연다.

```powershell
node demo.mjs check
node demo.mjs stop
```

| 명령 | 동작 |
| --- | --- |
| `setup <폴더>` | 기사 20편, 원본 80장, 근거 문서 40건·문단 61개, 화풍 9세트와 계정을 준비한다. 같은 자료를 재등록해도 중복되지 않는다. |
| `start` | 루프백에서 Spring Boot(8080)와 Express(3000)를 함께 실행한다. 일반 DB와 별개인 `data/newstoon-demo/`만 사용한다. |
| `check` | 준비 시 지정한 폴더와 실제 API의 원본·대사를 대조한다. 추천 질문 60개와 인용 문단, 추가 화풍 36장, 미지원 조합, 프론트 연결을 확인한다. |
| `stop` | 시연 터미널에 종료를 요청한다. 그 터미널이 직접 실행한 서버만 종료한다. Ctrl+C도 가능하다. |
| `reset` | 종료 후 전용 폴더를 `data/newstoon-demo.backup-<고유 ID>`로 옮긴다. 다음 `setup`은 새 DB로 시작한다. 백업에는 계정 해시와 시연 기록이 있어 공유하지 않는다. |

**문제가 생겼을 때**

- 포트 사용 중이면 3000·8080을 사용 중인 서버를 확인한다. 다른 시연이 실행 중이면 해당 저장소에서 `stop`을 실행한다. 자동으로 다른 프로세스를 종료하지 않는다.
- 누락·불일치가 있으면 #65 ZIP을 새 폴더에 풀어 `setup`에 경로를 다시 지정한다. DB 잠금은 해당 H2를 연 도구를 닫은 뒤 재시도한다. 저장된 이미지가 손상됐거나 암호를 잊은 경우 `stop → reset → setup`으로 다시 준비한다.
- 비정상 종료로 잠금이 남으면 먼저 준비 작업과 시연 프로세스가 모두 끝났는지 확인한다. 두 포트도 빈 상태에서만 `data/.newstoon-demo.lock`을 다른 이름으로 옮긴다. 소유 표식이 없는 기존 폴더는 덮어쓰지 않는다.

통계·공지·추가 회원 표본은 후속 작업에서 같은 자료 폴더에 두고 [시연 전용 등록기](backend/src/test/java/io/newstoon/seed/DemoSetup.java)에서 원본과 계정 등록 후 고유 키로 복원한다. 현재는 빈 통계와 공지로 시작한다. 시연용 등록기는 테스트 클래스 경로에만 있으며 서비스 JAR에 포함되지 않는다.

### GMS와 공공데이터포털 키 설정

기본 개발·CI·테스트 데이터 복원은 키 없이 실행합니다. 개인 키가 필요할 때만 [빈 양식](backend/config/application-secrets.example.yml)을 복사하세요. 아래 명령은 저장소 루트에서 실행하며 기존 개인 파일이 있으면 유지합니다.

```powershell
if (!(Test-Path -LiteralPath ./backend/config/application-secrets.yml)) {
    Copy-Item -LiteralPath ./backend/config/application-secrets.example.yml -Destination ./backend/config/application-secrets.yml
}
```

1. `backend/config/application-secrets.yml` 맨 위의 `NEWSTOON_GMS_API_KEY`에 GMS 키, `NEWSTOON_POLICY_SERVICE_KEY`에 공공데이터포털 정책뉴스 인증키를 따옴표 안에 입력합니다. 사용하지 않는 키는 비워 둡니다.
2. 필요할 때만 기사 문답은 `NEWSTOON_CHAT_ENABLED`, 관리자 시연 배치는 `NEWSTOON_GMS_ENABLED`를 켭니다. 두 기능 모두 기본값은 `false`입니다. 배치의 이미지 모델·크기·품질은 [팀 계정의 지원 옵션](docs/gms-compatibility.md)과 맞는지 확인하세요.
3. 아래처럼 `backend/`에서 서버를 시작하거나 재시작합니다. 기본 `local` 프로필은 현재 작업 폴더의 `config/application-secrets.yml`을 읽습니다. 경로를 바꾸려면 `NEWSTOON_SECRETS_FILE`에 절대 경로를 지정하세요. 같은 이름의 환경변수가 파일보다 우선합니다. 양식에서 대본·이미지·문답은 공통 키를 참조하며 `NEWSTOON_STORYBOARD_API_KEY`, `NEWSTOON_IMAGE_API_KEY`, `NEWSTOON_CHAT_API_KEY`를 각각 지정할 수도 있습니다.

**배포** 시 예시 파일의 키는 비워 두고 개인 파일은 Git, ZIP, JAR에 포함하지 마세요. `local` 외 프로필은 이 개인 파일을 자동으로 읽지 않습니다. 배포 서버의 환경변수로 용도별 설정을 주입하거나, 같은 양식을 서버 외부 파일로 마운트하고 `SPRING_CONFIG_ADDITIONAL_LOCATION=file:/run/secrets/application-secrets.yml`을 지정합니다. 테스트 전용 실행기는 유료 기능을 끈 상태로 실행합니다.

### 개발 서버 개별 실행

[1차 기능 통합 검증](docs/local-integration.md)에서 국내외 예시 등록, 관리자 배치 실행, 독자 기능과 출처 확인, 로컬 자료 복원 순서를 확인할 수 있습니다.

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

기본 개발 서버 주소는 Vue·Express가 `http://127.0.0.1:3000`, Spring Boot가 `http://127.0.0.1:8080`입니다.

[사전 제작 자료를 등록](docs/seed-import.md)한 뒤 Spring Boot를 실행하면 [피드 목록](http://127.0.0.1:8080/api/toons)과 `GET /api/toons/{toonId}`에서 국내외 뉴스툰을 조회할 수 있습니다. 등록한 공개본이 없으면 빈 목록이 반환됩니다. [필터와 상세 응답 확인 방법](docs/api/README.md)을 참고하세요.

[관리자 콘솔](http://127.0.0.1:3000/admin/batch)에서 정책브리핑과 Global Voices 배치를 실행하고 진행 상태를 확인합니다. 기본값은 MOCK입니다. [계정 준비 및 비용 없는 시연 절차](docs/api/admin-console.md)를 참고하세요. 홈과 릴스는 공개 피드를 페이지 단위로 불러옵니다. 발행된 기사가 없을 때와 서버 연결이 실패했을 때는 각각 안내를 표시합니다. 예시 기사와 임시 계정은 `frontend/`에서 `pnpm dev:feed`로 실행할 때만 사용합니다.

### 릴스에서 읽기

- [릴스](http://127.0.0.1:3000/reels)에서 좌우 방향키로 컷을, 위아래 방향키나 마우스 휠로 기사를 이동합니다. 하단에서 자동 재생을 멈추거나 컷당 시간을 2.5초·3.5초·5초 중에서 선택할 수 있습니다.
- **4컷 모아보기**에서 컷을 누르면 해당 장면을 크게 봅니다. 각 컷의 **질문**을 누르면 그 장면을 기준으로 **AI에게 질문하기**가 열립니다. [모아보기 조작법](docs/api/README.md#네-컷-한눈에-보기)을 참고하세요.
- 마지막 화면에서 출처를 확인하고 원문을 열 수 있습니다.

### 회원 인증과 관리자 권한

Spring Boot에서 `POST /api/auth/signup`으로 가입하고 `POST /api/auth/login`으로 JWT를 받습니다. `GET /api/auth/me`로 내 정보를 확인하고 `GET /api/admin/verify`로 관리자 권한을 확인합니다. [요청·응답과 로컬 확인 방법](docs/api/auth.md)에 오류 코드와 프론트엔드 연동 절차를 정리했습니다.

로컬 개발용 관리자 계정은 `backend/application-local.yml`(gitignore 대상) 또는 실행 환경변수에 아래 값을 설정하고 백엔드를 실행하면 해당 계정이 없을 때 자동으로 생성됩니다.

```yaml
NEWSTOON_ADMIN_EMAIL: admin@admin.com
NEWSTOON_ADMIN_PASSWORD: admin1234
NEWSTOON_ADMIN_NICKNAME: 관리자
```

- **로컬 관리자 아이디**: `admin@admin.com`
- **로컬 관리자 비밀번호**: `admin1234`

토큰은 30분간 유효합니다. 로컬 서버를 다시 시작하면 새로 로그인하세요. 공개 피드·상세, 이미지와 공지는 비회원도 조회할 수 있습니다. `pnpm dev`에서 독자로 로그인하면 토큰은 현재 탭의 메모리에만 남습니다. 새로고침 후 다시 로그인하면 반응과 저장함을 불러옵니다.

[관리자 회원 관리](http://127.0.0.1:3000/admin/members)에서 닉네임이나 이메일로 검색하고 권한과 이용 상태를 필터링합니다. 일반 회원을 정지하면 다음 인증 요청부터 기존 토큰을 거절합니다. 정지 해제 후에는 새로 로그인해야 합니다. [API와 화면 확인 절차](docs/api/admin-members.md)를 참고하세요.

### 좋아요와 저장함

로그인한 회원은 Spring Boot에서 `POST /api/toons/{toonId}/like`와 `POST /api/toons/{toonId}/bookmark`로 좋아요와 북마크를 각각 추가하거나 취소합니다. `GET /api/toons/{toonId}/reactions`는 내 상태와 전체 좋아요 수를, `GET /api/users/me/bookmarks`는 최근에 저장한 공개 기사부터 반환합니다. [응답 예시와 검증 절차](docs/api/reactions.md)를 참고하세요. 릴스와 지면에서 좋아요와 저장을 누르고, 저장함에서 기사를 선택하면 릴스로 돌아갑니다. 예시 전용 `pnpm dev:feed`에서는 서버 반응을 지원하지 않습니다.

### 한 줄 댓글

공개 기사별로 `GET /api/toons/{toonId}/comments`를 호출하면 비회원도 최신 댓글부터 읽을 수 있습니다. 로그인한 회원은 같은 주소에 `POST`로 1~300자 한 줄 댓글을 등록하고 본인 댓글만 `DELETE /api/comments/{commentId}`로 삭제할 수 있습니다. [요청 예시와 권한별 결과](docs/api/comments.md)를 참고하세요. 릴스 오른쪽 **댓글** 탭에서 [기사 전환과 작성·삭제 결과](docs/api/comments.md#화면-확인)를 확인할 수 있습니다.

### 기본 화풍과 기사별 화풍 변경

`GET /api/styles`에서 프리셋을 확인하고 `GET /api/toons/{toonId}/variants?styleKey=RETRO_COMIC`으로 완성된 네 컷을 읽습니다. 로그인 후 같은 경로에 `POST`하면 사전 제작본과 캐시를 먼저 찾습니다. 새 변형은 별도로 설정한 로컬 처리기에서만 만듭니다. [사전 제작 변형 등록과 API 연동](docs/api/variants.md)을 참고하세요.

**개인 설정 → 읽기 환경**에서 기본 선호 화풍을 정하면 해당 화풍이 준비된 기사에 자동으로 적용합니다. 릴스의 [화풍 변경](docs/api/variants.md#화면-확인)에서 현재 컷을 유지한 채 다른 그림을 보거나 **오리지널**로 돌아갈 수 있습니다. **직접 입력**은 로그인 후 사용할 수 있고, 로컬 생성이 꺼져 있으면 본인의 저장본만 찾습니다.

### 공지 관리와 홈 조회

[공지 관리](http://127.0.0.1:3000/admin/notices)에서 새 공지를 작성하면 기본으로 임시저장됩니다. **게시**를 누르면 독자의 공지 목록에 나타납니다. 홈과 릴스에는 공개된 고정 공지 중 가장 최근에 작성한 한 건을 배너로 표시합니다. 숨김 처리하면 [공개 목록과 상세](docs/api/notices.md)에서 제외됩니다.

### 로컬 DB와 테스트

`backend/`에서 실행하면 기본 `local` 프로필이 `backend/data/newstoon.mv.db`를 만듭니다. 같은 작업 디렉터리에서 재시작하면 기존 데이터를 다시 엽니다. IntelliJ의 작업 디렉터리도 `backend/`로 맞추거나, 두 실행 환경의 `NEWSTOON_DB_PATH`에 같은 절대 경로를 지정하세요. 예를 들어 `C:/dev/newstoon/data/newstoon`처럼 파일 확장자를 생략합니다. 같은 파일은 한 프로세스에서만 여세요.

- [H2 초기화 SQL](backend/src/main/resources/db/schema-h2.sql)은 없는 테이블과 뉴스툰의 생성 출처·대본·배치 실행 ID 열, 회원의 이용 상태·토큰 버전 열을 추가합니다. Spring Batch의 실행 이력은 같은 DB의 `BATCH_*` 테이블에 따로 남습니다. 기존 행의 출처는 확인되지 않은 채로 유지합니다. 새 DB가 필요하면 다른 파일 경로로 실행하세요. 기존 테이블의 열을 바꿀 때는 별도 변경 SQL이 필요합니다.
- [MyBatis 매퍼와 저장소](backend/src/main/java/io/newstoon/persistence/)에서 원문을 저장한 뒤 `NewsToonRepository.save`로 뉴스툰과 네 컷을 함께 저장합니다. 한 컷이라도 저장에 실패하면 뉴스툰과 컷을 모두 되돌리고, 먼저 저장해 둔 원문으로 재시도할 수 있습니다.
- `backend/`에서 `.\mvnw.cmd verify`를 실행하면 테스트용 Spring 컨텍스트마다 독립된 H2 메모리 DB를 사용합니다. [데이터 복원](backend/src/test/java/io/newstoon/persistence/DatabaseLifecycleTest.java)과 [GMS 중단 복구](backend/src/test/java/io/newstoon/ai/GmsRunRecoveryTest.java) 테스트는 임시 디렉터리에서 파일 DB를 닫고 다시 엽니다.

### 사전 제작 뉴스툰 등록

서버를 끄고 `backend/`에서 `.\mvnw.cmd package` 후 `java -jar target/newstoon-api-0.1.0-SNAPSHOT.jar --import-seed=./seed`를 실행합니다. [국내외 예시 만들기와 재등록 안내](docs/seed-import.md)에서 입력 파일, 별도 검증 DB, 정정과 실패 처리를 확인하세요. 이 명령은 로컬 파일만 읽고 GMS와 수집 API를 호출하지 않습니다.

### 기사별 RAG 자료 등록과 검증

[국내외 기사별 검증표](docs/api/rag/README.md)에서 정책브리핑과 Global Voices 원문, 추가 자료, 질문 10건의 기대 답변을 확인할 수 있습니다. `backend/`에서 `.\mvnw.cmd "-Dtest=RagEvidenceTest" test`를 실행하면 GMS 호출 없이 기사와 근거의 연결을 검사합니다.

[자료 등록과 갱신 안내](docs/api/rag/storage.md)에 따라 기사 등록 후 같은 로컬 DB에서 `java -jar target/newstoon-api-0.1.0-SNAPSHOT.jar --import-evidence=../docs/api/rag/evidence.json`을 실행합니다. 공급원·수집 키와 수정 차수가 일치해야 합니다. 등록 시 문단도 함께 색인합니다. #24에서 등록한 자료는 최신 자료 파일을 한 번 더 등록하면 문서 버전을 유지한 채 색인을 만들 수 있습니다. `backend/`에서 `.\mvnw.cmd "-Dtest=LocalEmbeddingTest,EvidenceStoreTest" test`로 중복 등록, 문단 교체, 검색을 확인합니다.

[기사별 근거 검색](docs/api/rag/README.md#기사별-근거-검색)은 공개 피드와 같은 기준으로 뉴스툰을 확인하고, 그 기사에 연결된 문단과 출처를 함께 반환합니다. `backend/`에서 `.\mvnw.cmd "-Dtest=ArticleRetrievalTest" test`로 기사 전환이나 출처 갱신 후 다른 자료가 섞이지 않는지 확인합니다.

[기사별 질문 API](docs/api/rag/chat.md)는 비회원과 회원 모두 `POST /api/toons/{toonId}/chat`으로 사용할 수 있습니다. `{"question":"키오스크"}`처럼 질문만 보내면 공개된 현재 기사에 연결한 자료를 발췌하고 인용 링크를 반환합니다. 근거가 부족하면 인용 목록을 비웁니다. 개발·시연 모두 외부 AI 호출 없이 동작합니다. [근거 등록](docs/api/rag/storage.md) 후 [릴스](http://127.0.0.1:3000/) 오른쪽 **AI 기사질문**에서 추천 질문을 눌러 보세요. 답변 아래의 번호를 누르면 원문이나 추가 자료가 새 탭에 열립니다. 공개본 상세 화면에서도 질문할 수 있습니다.

### 생성 전 기사 판정

수집한 `Article`을 [ArticleEligibility](backend/src/main/java/io/newstoon/collection/ArticleEligibility.java)의 `evaluate(article)`에 넘깁니다. 대본과 이미지를 생성하기 전에 [판정 결과](backend/src/main/java/io/newstoon/collection/ArticleDecision.java)를 확인하세요.

| 결과 | 처리 방법 |
| --- | --- |
| `NewArticle` | 이용 조건이 확인된 신규 기사입니다. 반환된 `article()`에 라이선스 정보가 들어 있습니다. |
| `Correction` | 정책기사의 수정 차수가 증가했습니다. 새 컷 저장 시 기존 기사 ID와 이전 수정 차수를 다시 확인할 수 있도록 함께 반환합니다. |
| `Skipped` | 생성하지 않습니다. `reason()`과 로그에 전재(`REPRINT`), 이용 조건 미확인(`UNVERIFIED_LICENSE`), 원문 조회 실패(`SOURCE_UNAVAILABLE`), 출처·차수 오류(`INVALID_SOURCE`, `INVALID_REVISION`), 중복(`DUPLICATE`), 이전 차수(`OUTDATED_REVISION`)를 구분합니다. |

- 정책브리핑은 [공공누리 제1유형](https://www.kogl.or.kr/info/licenseType1.do)만 대상으로 삼습니다. 같은 `NewsItemId`의 `ModifyId`는 숫자로 비교합니다.
- [Global Voices 이용 가이드](https://globalvoices.org/about/global-voices-attribution-policy/)에 따라 자체 기사 여부를 확인합니다. 신규 후보는 개별 원문을 조회해 대표 URL, 제목, 작성자, 미디어를 제외한 본문, 기사 크레딧의 CC BY 3.0 링크를 대조합니다. 전재 안내나 상충하는 조건이 있거나, 페이지 구조가 바뀌어 대조할 수 없으면 제외합니다. 문구와 HTML 구조를 이용하는 자동 검사이므로 새로운 전재 표기 방식이 생기면 규칙과 샘플을 함께 갱신하세요.
- 중복은 DB에 저장된 공급원과 기사 키 조합을 기준으로 판정합니다. 이 단계에서는 DB, 공개본, 캐시를 변경하지 않습니다. 동시에 실행되는 두 작업 간의 중복 저장은 저장 단계의 고유 제약으로 막습니다.

### 정책브리핑 기사 수집

[정책뉴스 API](https://www.data.go.kr/data/15095335/openapi.do)를 사용하는 [PolicyBriefingClient](backend/src/main/java/io/newstoon/collection/policy/PolicyBriefingClient.java)를 주입받아 `fetch(LocalDate)`를 호출하면 해당 날짜의 `List<Article>`을 반환합니다. 앱 시작 시 외부 요청이나 기사 저장은 실행하지 않습니다.

- `NewsItemId`와 `ModifyId`를 기사 키와 수정 차수로 보관합니다. 발행일은 최초 승인일인 `ApproveDate`를 사용합니다. `MinisterCode`가 비어 있으면 발행처에 ‘대한민국 정책브리핑’을 표시합니다.
- `KoglType`이 `1`인 기사만 반환합니다. HTML 본문은 이미지·영상과 그림 설명을 제외하고 텍스트로 변환합니다.
- `PolicyBriefingException.reason()`으로 키 누락(`MISSING_KEY`), 잘못된 키 인코딩(`INVALID_KEY`), 통신 실패(`REQUEST_FAILED`), HTTP·API 오류(`API_ERROR`), 잘못된 XML·필수 필드(`INVALID_RESPONSE`)를 구분합니다.

일반 `verify`와 CI는 인증키 없이 [XML 샘플](backend/src/test/resources/policy/response.xml)과 로컬 모의 서버로 검사합니다. 아래 실호출 테스트는 YAML을 읽지 않고 환경변수만 사용합니다. 실제 응답을 확인하려면 공공데이터포털에서 정책뉴스 API 활용을 신청하고, 실행 환경의 `NEWSTOON_POLICY_SERVICE_KEY`에 일반 인증키 또는 인코딩된 인증키를 설정하세요. `backend/`에서 아래 명령으로 [기후에너지환경부 기사](https://www.korea.kr/news/policyNewsView.do?newsId=148977599)를 대조합니다. 인증키와 요청 URL은 저장소나 MR에 남기지 마세요.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=PolicyBriefingLiveIT" test
```

### Global Voices RSS 기사 수집

[GlobalVoicesFeedClient](backend/src/main/java/io/newstoon/collection/globalvoices/GlobalVoicesFeedClient.java)를 주입받아 `fetch()`를 호출하면 [영문 RSS](https://globalvoices.org/feed/)에 있는 최신 기사를 `List<Article>`로 반환합니다. 별도 인증키는 필요 없습니다. 앱을 시작할 때 자동으로 수집하거나 저장하지 않습니다.

- `guid`가 없거나 공백이면 원문 `link`를 기사 키로 씁니다. `dc:creator`에서 작성자를 읽고, 발행일은 `pubDate`에 적힌 현지 날짜를 사용합니다.
- `content:encoded`에서 미디어, 사진 설명과 RSS 공통 안내를 덜어낸 본문을 읽습니다. 본문에 있는 제휴·전재 안내는 남깁니다. #6에서 이용 조건을 확인하기 전까지 `licenseCode`와 `licenseUrl`은 `null`이므로 수집 결과를 바로 DB에 저장하지 않습니다.
- 제목, 본문, 작성자, 발행일, 원문 링크 중 하나라도 누락되거나 유효하지 않으면 해당 기사를 건너뜁니다. 기사가 한 건도 없는 피드는 빈 목록을 반환합니다. 전체 항목이 유효하지 않거나 XML 형식이 잘못되면 `GlobalVoicesException`이 발생합니다. `reason()`으로 응답 형식 오류(`INVALID_RESPONSE`), 통신 실패(`REQUEST_FAILED`), HTTP 오류(`HTTP_ERROR`)를 구분합니다.

기본 `verify`와 CI는 [RSS 샘플](backend/src/test/resources/globalvoices/feed.xml)과 로컬 모의 서버를 사용합니다. 실제 피드의 첫 기사와 본문 길이를 확인하려면 `backend/`에서 아래 명령을 실행하세요.

```powershell
.\mvnw.cmd -B -ntp "-Dtest=GlobalVoicesLiveIT" test
```

### 기사 근거를 연결한 한국어 대본 생성

수집·판정을 거친 기사에 [StoryboardGenerator](backend/src/main/java/io/newstoon/storyboard/StoryboardGenerator.java)를 사용합니다. 아래는 `ArticleEligibility`가 반환한 신규 또는 정정 기사에 프리셋을 지정하는 예입니다.

```java
var run = policy.start(GenerationPolicy.Mode.MOCK);
var document = generator.generate(run, decision, "PASTEL_CUTE", List.of("BAMI", "YEONDU"));
var cut = document.storyboard().cuts().getFirst();
var original = document.evidenceFor(cut);
```

- [화풍과 등장인물](docs/comic-generation/presets.json)은 서버가 선택한 키로 조회합니다. 제외된 기사, 잘못된 화풍, 중복되거나 등록되지 않은 캐릭터는 모델 호출 전에 거절합니다.
- 실행을 생략한 `generator.generate(decision, styleKey, characterIds)`도 기본값은 `MOCK`입니다. 로컬 기사와 고정 문구로 검증용 네 컷을 만듭니다. 외부 전송은 없습니다.
- 본문은 문단별로, 한 줄짜리 본문은 문장별로 나눕니다. 승인된 GMS 실행에서만 [Spring AI ChatClient](https://docs.spring.io/spring-ai/reference/api/chatclient.html)에 [대본 작성 규칙](docs/comic-generation/storyboard.prompt.md)과 근거가 담긴 입력 JSON을 별도 메시지로 보냅니다. 모델이 작성하는 부분은 `storyboard`입니다. 출처와 근거, 이미지 규격은 서버가 결합합니다.
- [JSON 스키마](docs/comic-generation/contract.schema.json)와 서버 검사로 네 컷의 순서, 등장인물과 화자, 한국어 제목·자막, 근거 ID를 확인합니다. 자막과 보조 문구의 아라비아 숫자·백분율은 해당 컷의 근거와 대조합니다. 국내 기사에서는 년·월·일과 원·달러 금액 단위도 비교합니다. 날짜 조합, 신청 조건, 시행 여부와 번역의 의미는 `evidenceFor(cut)`이 돌려주는 원문을 함께 검토하세요.

### 개발 모드와 관리자 시연 배치

[뉴스툰 생성 배치](docs/news-toon-batch.md)는 공급원 하나에서 첫 적격 기사 한 건을 선택해 수집 → 대본 → 이미지 → 공개 순으로 처리합니다. 서버를 끄고 `backend/`에서 아래 명령을 실행하면 키 없이 각 공급원의 고정 샘플을 검증할 수 있습니다.

```powershell
.\mvnw.cmd package
java -jar target/newstoon-api-0.1.0-SNAPSHOT.jar --mock-batch=POLICY_BRIEFING
java -jar target/newstoon-api-0.1.0-SNAPSHOT.jar --mock-batch=GLOBAL_VOICES
```

`MOCK_COMPLETED`와 `cuts=4`가 나오면 출력된 폴더 ID로 `uploads/mock/<폴더 ID>/`의 JPEG 네 장을 확인하세요. 외부 수집과 GMS 호출, 피드 등록은 없습니다.

[GenerationPolicy](backend/src/main/java/io/newstoon/ai/GenerationPolicy.java)는 요청에 모드가 없으면 `MOCK`을 반환합니다. 예약 실행과 기동 시 Job 자동 실행은 꺼져 있습니다. 키만 추가해도 기본 동작은 같습니다.

| 구분 | 동작 |
| --- | --- |
| `MOCK` | 개발·CI 전용입니다. `run.publicationSource()`가 비어 있고 `run.recordsGmsUsage()`가 거짓입니다. 결과를 공개하거나 통계에 넣지 않습니다. |
| `GMS` | 서버가 허용하고 인증된 관리자가 명시적으로 선택해야 합니다. 실행당 대본은 한 번만 전송합니다. 실패하면 대체 생성 없이 중단합니다. |
| `PREGENERATED` | 사전 제작물의 등록 출처입니다. 실행 모드로 받지 않습니다. |
| `LOCAL` | 로컬 모델이 준비될 때까지 `UNSUPPORTED_MODE`로 거절합니다. |

관리자는 [배치 이력 API](docs/api/batch-executions.md)에서 `GET /api/admin/batch/executions`로 실행 목록을, `GET /api/admin/batch/executions/{executionId}`로 단계별 진행 상황을 확인할 수 있습니다. 같은 DB로 서버를 다시 켜고 로그인하면 이전 MOCK 이력도 조회할 수 있습니다.

[NewsToonCreateJob](backend/src/main/java/io/newstoon/batch/NewsToonCreateJob.java)의 `run(provider, date, mode)`는 Spring Batch 실행 ID가 생긴 뒤 권한과 서버 설정을 확인합니다. GMS는 인증된 `ROLE_ADMIN`의 명시적 요청에만 허용합니다. CLI는 MOCK 전용입니다. 웹에서는 [관리자 배치 실행·재실행](docs/api/batch-run.md)의 `POST /api/batch/run`으로 공급원과 모드를 지정합니다. 응답의 `Location`에서 진행 상황을 확인하세요. 키와 원문을 요청 파라미터나 실행 이력에 넣지 마세요.

### AI 용도별 설정과 요청 한도

[설정 코드](backend/src/main/java/io/newstoon/ai/AiSettings.java)는 `NEWSTOON_<용도>_<항목>`을 읽습니다. 서버는 키 없이 시작할 수 있습니다. GMS 실행을 열 때 대본·이미지 설정을 모두 검사합니다. 각 용도의 키는 [서버 전용 설정](#gms와-공공데이터포털-키-설정)에만 두세요.

| 용도 | 현재 적용 범위 | 전용 설정과 기본값 |
| --- | --- | --- |
| `STORYBOARD` | 한국어 4컷 대본, JSON 객체 응답 | 입력 16,384, 출력 2,048토큰 |
| `CHAT` | 외부 모델용 설정과 대화 이력 검사. 기사별 로컬 문답은 사용하지 않음 | 입력 16,384, 출력 2,048토큰 |
| `IMAGE` | 본편 4컷 생성 | `MAX_IMAGES` 기본 1장. `SIZES`와 `QUALITIES`에는 공급자가 허용하는 값을 쉼표로 구분해 지정 |
| `EMBEDDING` | 외부 모델의 문단별 입력 검사 전용. [로컬 문단 색인](docs/api/rag/storage.md)은 이 설정을 사용하지 않음 | `MAX_INPUT_TOKENS` 기본 8,191, `MAX_BATCH_SIZE` 기본 1개 |

- 공통 설정은 `API_KEY`, `MODEL`, `PROVIDER`, `BASE_URL`, `TIMEOUT_SECONDS`(기본 60초)입니다. GMS 실행에서는 대본과 이미지 모두 [호환표](docs/gms-compatibility.md)의 GMS 기본 주소를 명시해야 합니다. 다른 공급자나 임의의 주소는 거절합니다.
- 대본·문답은 `MAX_INPUT_TOKENS`, `MAX_OUTPUT_TOKENS`를 지정할 수 있습니다. [출력 옵션](https://docs.spring.io/spring-ai/reference/api/chat/openai-chat.html)은 모델에 맞춰 `OUTPUT_PARAMETER`에 `MAX_COMPLETION_TOKENS`(기본) 또는 `MAX_TOKENS` 중 하나를 지정합니다. [SSAFY GMS 호환표와 검증 절차](docs/gms-compatibility.md)에서 모델별 경로, 토큰 단가, 대본 설정 예시와 실호출 전에 확인할 항목을 볼 수 있습니다.
- [입력량 계산](backend/src/main/java/io/newstoon/ai/TokenBudget.java)은 [텍스트 대화 추정 방식](https://developers.openai.com/cookbook/examples/how_to_count_tokens_with_tiktoken/)에 따라 역할과 메시지 구분자까지 포함합니다. 대본의 지시문·스키마·기사와 문답의 이전 대화 모두 검사합니다. `CONTEXT_WINDOW` 및 라이브러리가 아는 모델 문맥 한도에서 출력 예약량을 뺀 값과 입력 상한 중 작은 값을 사용합니다. 임베딩은 출력 예약 없이 문단별로 검사합니다.
- `ENCODING` 기본값 `AUTO`는 JTokkit의 모델명 매핑을 사용합니다. 등록되지 않은 별칭은 텍스트를 UTF-8 바이트 수로 보수적으로 계산해 한국어 입력이 일찍 차단될 수 있습니다. 공급자 사양에 맞게 `O200K_BASE` 또는 `CL100K_BASE`와 `CONTEXT_WINDOW`를 지정하세요. 사전 추정과 공급자의 사용량은 다를 수 있습니다. [호출별 사용량과 기사별 예상 비용](docs/ai-usage.md)은 전송 시도의 단가로 계산합니다. [실행별 한도와 차단 사유](docs/ai-usage.md#실행별-한도와-차단-사유)는 같은 H2 파일에 저장된 전송 기록을 기준으로 확인합니다.

기본 개발·CI에는 별도 설정이 필요 없습니다. 시연을 준비할 때 다음 한도와 [대본·이미지 설정](docs/gms-compatibility.md)을 갖추고, 승인된 시연 동안만 서버에서 `NEWSTOON_GMS_ENABLED=true`로 변경하세요.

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

### 본편 이미지

[4컷 생성과 저장 절차](docs/panel-images.md)에 따라 같은 실행에서 검증된 대본을 사용합니다. `NEWSTOON_UPLOAD_ROOT` 기본값은 `./uploads`입니다. MOCK 결과는 비공개이며, 게시한 네 장이 모두 유효할 때만 이미지 URL로 조회할 수 있습니다.

### GMS 사용량 확인

승인된 대본 요청은 H2의 `ai_usage`에 기록합니다. 대본과 토큰 수를 한 응답에서 읽습니다. 대본 검증에 실패하거나 기사 저장을 롤백해도 해당 호출 기록은 남습니다. `MOCK`, 사전 제작 등록, 로컬 처리와 캐시 적중은 집계에서 제외합니다.

[사용량 매퍼](backend/src/main/java/io/newstoon/ai/AiUsageMapper.java)의 `summarize(provider, key)`로 기사 차수·용도·통화별 금액을, `summarizeGeneration(requestId)`로 배치 실행·통화별 금액을 확인합니다. `unknownCount`가 양수이면 `knownCost`는 확인 가능한 건의 소계입니다. 모든 비용이 미확인이면 금액은 `null`입니다.

## AI와 협업하는 작업 절차

처음 합류할 때는 SSAFY GitLab에서 프로젝트 접근 권한을 확인하고 저장소를 복제합니다. AI 도구에서도 같은 저장소 루트를 엽니다.

```shell
git clone newstoon
cd newstoon
```

### 1. GitLab 이슈 고르기

**Work items**에서 담당 이슈를 확인합니다. 새 작업이면 기본 양식으로 이슈를 만들고 담당자, 작업 범위, 완료 조건, 검증 방법을 적습니다. 선행 작업이 있으면 해당 이슈 번호도 연결합니다. 한 이슈의 완료 조건은 한 MR에서 검토할 수 있는 단위로 잡습니다.

### 2. 최신 main에서 작업 브랜치 만들기

`git status --short --branch`로 현재 브랜치와 수정 파일을 확인합니다. 작업 브랜치는 `<이슈번호>-<영문-kebab-case>` 형식을 사용합니다. 아래 명령의 `12-ai-workflow-readme`는 예시이므로 실제 이슈 번호와 작업 이름으로 바꿉니다.

```shell
git fetch origin
git switch --no-track -c 12-ai-workflow-readme origin/main
```

이미 원격에 작업 브랜치가 있으면 `git switch --track origin/12-ai-workflow-readme`로 이어서 작업합니다. 로컬에도 있으면 `git switch 12-ai-workflow-readme`로 전환합니다.

### 3. AI에 이슈와 완료 조건 전달하기

아래 요청문에 이슈 내용과 검증 방법을 넣어 사용합니다. AI가 비공개 이슈 링크를 읽을 수 없는 경우에는 작업 범위와 완료 조건을 직접 붙여 넣습니다. API 키와 인증 토큰은 로컬 환경 변수에 보관합니다.

```text
뉴스툰 이슈 #번호를 작업해 주세요.

- [이슈 링크와 제목]
- [작업 범위와 변경할 폴더]
- [완료 조건과 검증 방법]
- [선행 이슈 또는 참고 문서]

README.md와 docs/development-workflow.md를 먼저 읽고 현재 브랜치와 변경 파일을 확인해 주세요.
브랜치가 없으면 최신 origin/main에서 이슈번호-영문-kebab-case 형식으로 만들어 주세요.
기존 작업을 보존하면서 이슈 범위 안에서 수정하고, 관련 검증을 직접 실행해 주세요.
변경 파일과 이유, 완료 조건별 결과, 실행한 명령의 결과, 실행하지 못한 항목과 이유를 알려 주세요.
커밋·푸시·MR까지 요청받은 경우에는 README의 제목과 본문 규칙을 적용해 주세요.
```

### 4. 변경 검토와 로컬 검증

팀원이 `git diff`로 AI가 변경한 파일을 검토하고 이슈의 완료 조건을 확인합니다. 바뀐 영역의 명령을 실행하고, 프론트엔드와 백엔드가 함께 바뀌면 두 작업을 모두 확인합니다. 문서 변경은 링크, 경로, 예제 명령을 실제 저장소와 대조합니다.

| 영역 | 실행 위치 | 검증 명령 |
| --- | --- | --- |
| 프론트엔드 | `frontend/` | `pnpm install --frozen-lockfile` 후 `pnpm lint`, `pnpm test`, `pnpm build` |
| 백엔드 | `backend/` | Windows에서 `.\mvnw.cmd verify`, Linux/macOS에서 `./mvnw verify` |

### 5. 커밋하고 main 대상 MR 열기

커밋과 MR 제목은 `<type>: <변경 요약>` 형식을 사용합니다. 유형은 `feat`, `fix`, `refactor`, `test`, `docs`, `build`, `ci`, `chore`, `revert` 중에서 고릅니다. 아래는 README만 바꾼 경우의 예입니다. 실제 변경 파일과 브랜치 이름에 맞춰 실행합니다.

```shell
git add -- README.md
git diff --cached
git diff --cached --check
git commit -m "docs: AI 협업 작업 절차 추가"
git push -u origin 12-ai-workflow-readme
```

GitLab에서 작업 브랜치를 소스, `main`을 대상으로 MR을 엽니다. 기본 양식에 변경 이유, 실행한 검증과 결과, 확인이 필요한 내용을 작성합니다. 이슈의 완료 조건을 충족하면 `Closes #12`, 후속 작업이 남으면 `Related to #12`로 연결합니다. 작업 중 리뷰가 필요하면 Draft MR로 엽니다.

### 6. CI와 팀원 리뷰를 확인하고 병합하기

MR의 **Pipelines**에서 최신 커밋의 `mr_conventions`, `backend_verify`, `frontend_build` 결과를 확인합니다. CI가 실패하면 실패한 작업 로그를 열고 수정 커밋을 올립니다. `Pending`이 계속되면 병합 담당자에게 Runner 상태를 확인합니다. 현재 Runner를 실행하는 PC와 Docker Desktop이 켜져 있어야 작업이 시작됩니다.

작성자 외 팀원 한 명이 변경을 리뷰합니다. 최신 CI가 통과하고 리뷰 스레드가 모두 해결되면 병합 담당자가 Squash 병합합니다. 병합 후 `main` 파이프라인과 연결 이슈의 상태를 확인합니다.

[개발 워크플로와 GitLab 설정](docs/development-workflow.md) · [이슈 양식](.gitlab/issue_templates/Default.md) · [MR 양식](.gitlab/merge_request_templates/Default.md)

## 기획 점검

- **국내·해외 모두 필수**입니다. 국내는 정책브리핑 API, 해외는 Global Voices RSS를 사용합니다.
- 국내 기사는 `NewsItemId`와 `ModifyId`, 해외 기사는 RSS `guid`와 원문 링크로 구분합니다. 국내 수정본은 재생성 대상으로 처리합니다.
- 공공누리 제1유형과 CC BY 적용 여부를 기사별로 확인합니다. 해외 제휴 전재물은 생성 대상에서 제외하고, 원문·작성자·라이선스·재구성 여부를 표시합니다.
- 두 공급원에서 실제로 받은 기사 한 건씩이 출처와 함께 4컷으로 표시되고, 배치를 다시 돌려도 중복 등록이 없어야 MVP로 봅니다.

기사 수집 Job, 4컷 생성, 인증 및 서비스 피드의 전체 흐름은 기획 문서에서 확인할 수 있습니다.

[4컷 생성 규격과 캐릭터 프리셋](docs/comic-generation/README.md)

[통합 기획서](docs/NEWSTOON_기획서.md) · [WBS](docs/WBS.md) · [간트 차트](docs/GANTT_CHART.md) · [유스케이스](docs/USE_CASE.md)
