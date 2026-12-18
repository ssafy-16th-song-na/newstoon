# 뉴스툰(NewsToon) 로컬 실행 가이드

**Vue 3.5 + Vite 8 + JavaScript + Node.js 24 + pnpm 11** 프론트엔드를 로컬에서 실행하고, 별도 백엔드 REST API 서버와 연동하는 방법을 안내합니다.

> 공개 피드와 기사 질문은 `.env`나 외부 AI 키 없이 동작합니다. 기존 화풍 변경은 별도 기능입니다.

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

[로컬 서버 안내](../README.md)에 따라 Spring Boot를 `127.0.0.1:8080`에서 실행하고, 이 폴더에서 아래 명령으로 Vue와 Express를 함께 시작합니다.

```bash
pnpm dev
```

[릴스](http://127.0.0.1:3000/) 오른쪽에서 기사 질문을 보낼 수 있습니다. [검증 절차](../docs/api/rag/chat.md#화면-확인)를 참고하세요. Express가 공개 피드와 질문을 Spring Boot로 전달합니다. Vite 설정 파일은 수정할 필요가 없습니다.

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
| 공개 피드 | `GET` | `/api/toons`, `/api/toons/{toonId}` | 목록 및 공개본 |
| 기사 질문 | `POST` | `/api/toons/{toonId}/chat` | 질문 하나에 대한 발췌와 출처 |
| AI 기능 | `POST` | `/api/remix` | 4컷 만화 화풍 변경(리믹스) |

> 실제 공개본이 없거나 연결에 실패하면 화면에서 기존 예시 기사로 전환합니다. 이때와 `pnpm dev:feed`를 사용할 때는 예시 기사에 질문을 보낼 수 없습니다.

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
- **공개 피드 연결 오류**가 나면 Spring Boot의 8080 포트와 `pnpm dev` 실행 여부를 확인하세요.
- **Node.js 버전 불일치**: `nvm` 사용 시 프로젝트 루트에서 `nvm use`를 실행하면 `.nvmrc` 기준 Node 24로 전환됩니다.
