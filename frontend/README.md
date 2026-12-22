# 뉴스툰 프론트엔드

Node.js 24와 pnpm 11을 사용합니다. [로컬 실행 가이드](LOCAL_SETUP.md)에 따라 Spring Boot를 시작한 뒤 이 폴더에서 실행하세요.

```sh
pnpm install --frozen-lockfile
pnpm dev
```

[홈](http://127.0.0.1:3000/home)에 등록된 기사가 없으면 빈 화면 안내가 표시됩니다. 별도 ZIP을 받은 경우 [팀 테스트 데이터 11편](../README.md#팀-테스트-데이터-11편) 또는 [계정 포함 시연 20편](../README.md#시연-환경-한-번에-준비하기) 중 갖고 있는 자료에 맞는 절차로 실행하세요.

[릴스](http://127.0.0.1:3000/reels)의 화풍 변경은 [Spring Boot 변형 API](../docs/api/variants.md)와 연결됩니다. 프론트엔드에 모델 키를 설정할 필요가 없습니다. 예시 피드만 실행하는 `pnpm dev:feed`에서는 화풍 요청을 보내지 않습니다. 관리자 배치 UI만 확인할 때는 `pnpm demo:batch`로 [독립 시연 화면](http://127.0.0.1:3220/admin/batch)을 엽니다.

## 폴더 안내

- `src/components/`에 독자 화면을 두고 마이페이지의 세부 탭은 `profile/`에서 관리합니다.
- `src/admin/`은 관리자 API와 상태 관리, `src/admin/components/`는 관리자 화면을 담당합니다.
- `mocks/`의 예시 피드, 임시 계정, 만화 이미지는 `pnpm dev:feed`에서 사용합니다. 발행한 기사의 이미지는 Spring Boot에서 제공합니다.
- `test/`의 `*.test.js`는 `pnpm test`로 모두 실행됩니다. 기능별로는 `pnpm test:reels` 같은 기존 명령도 지원합니다.

[CI와 같은 검증](../docs/development-workflow.md)은 `pnpm lint`, `pnpm test`, `pnpm build` 순으로 실행하세요.
