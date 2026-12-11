# 뉴스툰(NewsToon) 로컬 실행 가이드

**Vue 3.5 + Vite 8 + JavaScript + Node.js 24 + pnpm 11** 프론트엔드를 로컬에서 실행하고, 별도 백엔드 REST API 서버와 연동하는 방법을 안내합니다.

> 별도의 백엔드 REST API 서버에서 AI 호출·DB·인증을 처리하는 구조이므로, 프론트엔드 로컬 실행 시 **`.env` 환경변수 설정은 필요하지 않습니다.**

---

## 1. 사전 요구사항

- **Node.js**: `24.0.0` 이상 (`.nvmrc` 기준 `24`)
- **pnpm**: `11.0.0` 이상

```bash
node -v
pnpm -v
```

### pnpm 11 설치/활성화 (미설치 시)

```bash
corepack enable
corepack prepare pnpm@11.0.0 --activate
```

또는 전역 설치:

```bash
npm install -g pnpm@11
```

---

## 2. 의존성 설치

```bash
pnpm install
```

---

## 3. 로컬 실행 방법

### 방법 A. 별도 백엔드 REST API와 연동하여 실행 (권장)

프론트엔드의 모든 API 요청은 `/api/...` 상대 경로로 호출됩니다. `vite.config.js`의 `server.proxy`에 백엔드 서버 주소를 지정하면 CORS 문제 없이 바로 연동할 수 있습니다.

1. `vite.config.js`의 `server` 항목에 `proxy` 추가 (예: 백엔드가 `8080` 포트인 경우):

```js
server: {
  port: 3000,
  proxy: {
    "/api": {
      target: "http://localhost:8080",
      changeOrigin: true,
    },
  },
},
```

2. Vite 개발 서버 실행:

```bash
pnpm exec vite --port 3000
```

3. 브라우저에서 **http://localhost:3000** 접속

### 방법 B. 내장 임시 서버로 UI만 빠르게 확인

백엔드 서버를 아직 띄우지 않은 상태에서 화면과 흐름만 확인할 때는 기본 스크립트로 바로 실행할 수 있습니다.

```bash
pnpm dev
```

브라우저에서 **http://localhost:3000** 접속 (`.env` 설정 없이도 기본 화면, 로그인 UI, 마이페이지, 관리자 콘솔 확인 가능).

---

## 4. 프론트엔드 연동 REST API 목록

현재 프론트엔드에서 `fetch("/api/...")`로 호출하는 엔드포인트입니다. 백엔드 REST API 구현 시 경로와 응답 형식을 맞추거나 프론트엔드 호출부를 변경해 연동하세요.

| 구분 | Method | Endpoint | 용도 |
| :--- | :--- | :--- | :--- |
| 독자 인증 | `POST` | `/api/user/auth/register` | 독자 회원가입 |
| 독자 인증 | `POST` | `/api/user/auth/login` | 독자 로그인 (Bearer 토큰 발급) |
| 독자 인증 | `POST` | `/api/user/auth/logout` | 독자 로그아웃 |
| 마이페이지 | `PATCH` | `/api/user/profile` | 개인정보 및 읽기 환경 수정 |
| 마이페이지 | `PUT` | `/api/user/password` | 비밀번호 변경 |
| 마이페이지 | `DELETE` | `/api/user/account` | 회원 탈퇴 |
| 관리자 인증 | `GET` | `/api/admin/auth/status` | 관리자 초기 설정 여부 확인 |
| 관리자 인증 | `POST` | `/api/admin/auth/setup` | 최초 관리자 계정 설정 |
| 관리자 인증 | `POST` | `/api/admin/auth/login` | 관리자 로그인 (Bearer 토큰 발급) |
| 관리자 인증 | `GET` | `/api/admin/verify` | 관리자 세션 검증 |
| 관리자 인증 | `POST` | `/api/admin/auth/logout` | 관리자 로그아웃 |
| AI 기능 | `POST` | `/api/chat` | AI 기사질문 응답 생성 |
| AI 기능 | `POST` | `/api/remix` | 4컷 만화 화풍 변경(리믹스) |

> **참고**: 4컷 만화 목록(`src/data/mockToons.js`)과 관리자 배치 현황·신문별 통계·공지사항·회원 목록(`src/data/adminData.js`)은 현재 프론트엔드 초기 데이터로 구성되어 있으며, 백엔드 REST API가 준비되면 해당 데이터 로딩 부분만 `fetch("/api/...")`로 교체하시면 됩니다.

---

## 5. 프로덕션 빌드

정적 파일(`dist/`)만 빌드하여 Nginx, CDN 또는 백엔드 정적 리소스 서버에 배포할 수 있습니다.

```bash
pnpm build
```

빌드 결과물 로컬 미리보기:

```bash
pnpm preview
```

---

## 6. 기타 명령어 및 문제 해결

```bash
# JS 문법 검사
pnpm lint

# 빌드 결과물(dist) 삭제
pnpm clean
```

- **포트 3000 충돌 (`EADDRINUSE`)**: 기존 3000 포트 프로세스를 종료하거나 `--port 5173` 등 다른 포트로 실행하세요.
- **API 호출 시 CORS 오류**: 프론트엔드에서 백엔드 도메인을 직접 호출하는 대신 위 `vite.config.js`의 `server.proxy`를 사용하거나, 백엔드 서버에서 `http://localhost:3000` 오리진을 허용해 주세요.
- **Node.js 버전 불일치**: `nvm` 사용 시 프로젝트 루트에서 `nvm use`를 실행하면 `.nvmrc` 기준 Node 24로 전환됩니다.
