# 뉴스툰 프론트엔드

Node.js 24와 pnpm 11을 사용합니다. [로컬 실행 가이드](LOCAL_SETUP.md)에 따라 Spring Boot를 시작한 뒤 이 폴더에서 실행하세요.

```sh
pnpm install --frozen-lockfile
pnpm dev
```

[릴스](http://127.0.0.1:3000/)의 화풍 변경은 [Spring Boot 변형 API](../docs/api/variants.md)와 연결됩니다. 프론트엔드에 모델 키를 설정할 필요가 없습니다. 예시 피드만 실행하는 `pnpm dev:feed`에서는 화풍 요청을 보내지 않습니다.

[테스트 및 빌드](../docs/development-workflow.md) 명령은 CI와 동일합니다.
