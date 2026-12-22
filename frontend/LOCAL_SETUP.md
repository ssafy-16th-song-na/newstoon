# 뉴스툰(NewsToon) 로컬 실행 가이드

**Vue 3.5 + Vite 8 + JavaScript + Node.js 24 + pnpm 11** 프론트엔드를 로컬에서 실행하고, 별도 백엔드 REST API 서버와 연동하는 방법을 안내합니다.

> 공개 피드, 기사 질문과 사전 제작 화풍 조회는 `.env`나 외부 AI 키 없이 동작합니다.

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
pnpm install --frozen-lockfile
```

---

## 3. 로컬 실행 방법

[로컬 서버 안내](../README.md)에 따라 Spring Boot를 `127.0.0.1:8080`에서 실행하고, 이 폴더에서 아래 명령으로 Vue와 Express를 함께 시작합니다.

```bash
pnpm dev
```

[릴스](http://127.0.0.1:3000/reels) 오른쪽에서 기사 질문을 보낼 수 있습니다. [검증 절차](../docs/api/rag/chat.md#화면-확인)를 참고하세요. Express가 공개 피드와 질문을 Spring Boot로 전달합니다. Vite 설정 파일은 수정할 필요가 없습니다.

---

## 4. 프론트엔드 연동 REST API 목록

기본 실행에서 독자는 Spring Boot에 가입하고 로그인합니다. 로그인 상태는 탭 메모리에만 남습니다. `pnpm dev:feed`는 기존 Express 예시 계정으로 프로필 편집·비밀번호 변경·탈퇴를 시험하는 모드입니다. 실제 좋아요와 저장함은 `pnpm dev`에서 [화면 확인 절차](../docs/api/reactions.md#화면-확인)를 따르세요.

| 구분 | Method | Endpoint | 용도 |
| :--- | :--- | :--- | :--- |
| 독자 인증 | `POST` | `/api/auth/signup`, `/api/auth/login` | 회원가입 후 로그인 |
| 댓글 | `GET`, `POST` | `/api/toons/{toonId}/comments` | [비회원도 조회 가능, 회원만 작성](../docs/api/comments.md#화면-확인) |
| 댓글 | `DELETE` | `/api/comments/{commentId}` | 본인 글 확인 후 삭제 |
| 기사 반응 | `GET` | `/api/toons/{toonId}/reactions` | 내 반응과 좋아요 수 |
| 기사 반응 | `POST` | `/api/toons/{toonId}/like`, `/api/toons/{toonId}/bookmark` | 좋아요 또는 저장 전환 |
| 저장함 | `GET` | `/api/users/me/bookmarks` | 최근 저장한 공개 기사부터 조회 |
| 관리자 인증 | `POST` | `/api/admin/auth/login` | 관리자 세션 발급 |
| 관리자 인증 | `GET` | `/api/admin/verify` | 관리자 세션 검증 |
| 관리자 인증 | `POST` | `/api/admin/auth/logout` | 관리자 로그아웃 |
| 공개 피드 | `GET` | `/api/toons`, `/api/toons/{toonId}` | 목록 및 공개본 |
| 기사 질문 | `POST` | `/api/toons/{toonId}/chat` | 질문 하나에 대한 발췌와 출처 |
| 화풍 | `GET` | `/api/styles`, `/api/toons/{toonId}/variants` | [등장인물과 준비된 프리셋 조회](../docs/api/variants.md#화면-확인) |
| 화풍 | `POST` | `/api/toons/{toonId}/variants` | 독자 로그인 후 저장본 조회 또는 로컬 생성 |
| 화풍 | `GET` | `/images/variants/{variantId}/01.jpg`~`04.jpg` | 직접 입력 이미지는 작성자만 조회 |

> 일반 실행에서는 공개 기사가 없거나 연결이 실패하면 안내 화면이 표시됩니다. `pnpm dev:feed`에서만 예시 기사와 시험용 계정을 사용합니다. 이 모드에서는 기사 질문과 화풍 요청을 보내지 않습니다.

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

# 전체 테스트 (CI와 동일)
pnpm test

# 빌드 결과물(dist) 삭제
pnpm clean
```

- **포트 3000 충돌 (`EADDRINUSE`)**: 기존 3000 포트 프로세스를 종료하거나 프론트엔드 `.env`에 `PORT=5173` 등 다른 포트를 지정하고 다시 실행하세요.
- **공개 피드 연결 오류**가 나면 Spring Boot의 8080 포트와 `pnpm dev` 실행 여부를 확인하세요.
- **Node.js 버전 불일치**: `nvm` 사용 시 프로젝트 루트에서 `nvm use`를 실행하면 `.nvmrc` 기준 Node 24로 전환됩니다.
