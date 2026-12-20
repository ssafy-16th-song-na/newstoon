# 뉴스툰 개발 워크플로

GitLab 이슈에서 작업을 시작하고, 최신 `main`에서 작업 브랜치를 만든다. MR에서 변경을 검토하고 최신 커밋의 CI를 확인한 뒤 Squash 병합한다. `rpg-auction`의 이슈 정의, 커밋 형식, 리뷰와 병합 흐름을 바탕으로 정했다.

## 이슈와 브랜치

1. 이슈 하나에 검증 가능한 목표 하나를 둔다. 담당자를 지정하고 작업 범위, 완료 조건, 선행 이슈, 검증 방법을 적는다.
2. GitLab에서 이슈의 **Create merge request**로 브랜치를 만들거나, 로컬에서 갱신한 `origin/main`을 기준으로 만든다. 이름은 `<이슈번호>-<영문-kebab-case>`를 사용한다. 이슈 12의 브랜치 예시는 `12-policy-reader`다. [이슈와 MR 연결][issue-link]
3. 커밋 하나에 변경 의도 하나를 담는다. 커밋과 MR 제목은 `<type>: <변경 요약>`을 사용한다. 유형은 `feat`, `fix`, `refactor`, `test`, `docs`, `build`, `ci`, `chore`, `revert`를 사용한다.

```text
feat: 정책브리핑 수집기 추가
fix: Global Voices 제휴 전재물 제외
ci: 뉴스툰 백엔드 검증 추가
```

커밋 전에 스테이징할 파일을 확인하고 `git diff --cached --check`를 실행한다. 푸시한 브랜치에서 최신 `main`이 필요하면 `git fetch origin` 후 `origin/main`을 병합한다.

## MR과 리뷰

1. MR은 이슈의 완료 조건을 확인할 수 있는 단위로 연다. 작업 중 피드백을 받을 때는 Draft로 표시한다.
2. 본문에 변경 이유, 관련 이슈, 검증 명령과 결과를 적는다. 완료 조건을 만족하는 MR에는 `Closes #12`를 넣는다. 후속 작업이 남아 있으면 GitLab이 자동 삽입한 닫기 문구도 `Related to #12`로 바꾼다. [이슈 닫기 패턴][issue-close]
3. 협업 중에는 작성자 외 한 명이 리뷰한다. 수정 커밋이 올라오면 리뷰어가 해결을 확인하고 해당 스레드를 닫는다. 실행하지 못한 검증은 MR에 이유를 적는다.
4. 최신 커밋의 CI가 통과하고 검토 스레드가 해결되면 `main`에 Squash 병합한다. Squash 제목은 MR 제목을 사용한다. 병합 후 `main` 파이프라인과 연결 이슈 상태를 확인하고 병합된 작업 브랜치를 정리한다. 되돌릴 변경은 `revert:` 제목의 MR로 올린다.

## CI와 로컬 검증

`main` 대상 MR과 `main` 푸시에서 백엔드와 프론트엔드를 검증한다. MR에서는 이슈 번호가 붙은 브랜치와 제목 형식도 검사한다. 브랜치 커밋 제목은 리뷰에서 확인한다. MR 제목만 수정한 경우 MR의 **Pipelines** 탭에서 새 파이프라인으로 검사 결과를 갱신한다.

| 검사 | CI | 로컬 |
| --- | --- | --- |
| 백엔드 | Java 21 · Maven 3.9.16에서 `mvn -B -ntp verify` | `backend/`에서 Windows `.\mvnw.cmd verify`, Linux/macOS `./mvnw verify` |
| 프론트엔드 | Node.js 24 · 피드·릴스·관리자 배치·시청 통계·회원·공지·기사 질문·반응·댓글·화풍 테스트와 Vue 빌드 | `frontend/`에서 `pnpm install --frozen-lockfile`, `pnpm test:feed`, `pnpm test:reels`, `pnpm test:batch`, `pnpm test:statistics`, `pnpm test:members`, `pnpm test:notices`, `pnpm test:chat`, `pnpm test:reactions`, `pnpm test:comments`, `pnpm test:variants`, `pnpm build` |

프론트엔드와 백엔드는 [같은 피드 예시](api/README.md)를 읽는다. 프론트엔드는 모의 HTTP 응답을 확인하고 백엔드는 JSON 스키마와 예시의 일치 여부를 검사한다. Runner에는 CI 이미지를 사용하는 Docker 또는 Kubernetes 실행 환경이 필요하다. 검증은 운영 DB와 외부 뉴스·AI 키 없이 실행된다.

## SSAFY GitLab 프로젝트 설정

CI 통과를 병합 조건으로 적용하기 전에 Runner를 연결해 `main` 파이프라인이 성공하는지 확인한다.

| GitLab 설정 | 적용할 값 |
| --- | --- |
| 기본 브랜치 및 이슈 | `main`, 기본 브랜치 병합 시 참조한 이슈 자동 닫기 |
| **Settings → Repository → Branch rules** | `main`의 **Allowed to push and merge**는 **No one**. **Allowed to merge**는 팀의 병합 담당 역할. 강제 푸시 비활성화 |
| **Settings → Merge requests** | 병합 방식 **Fast-forward merge**, **Squash commits**는 **Require**, 병합 시 작업 브랜치 삭제 기본 선택 |
| **Merge checks** | **All threads must be resolved** 활성화. Runner에서 첫 파이프라인이 성공하면 **Pipelines must succeed**를 활성화한다. 건너뛴 파이프라인의 병합 허용은 비활성화 |
| 리뷰 승인 | 필수 승인 규칙을 지원하면 작성자 외 1인 승인 설정. 해당 설정이 제공되지 않으면 병합 담당자가 리뷰 기록 확인 |

Squash 메시지 기본값은 GitLab의 `%{title}`을 사용한다. 이슈와 MR 양식은 `.gitlab/`의 `Default.md`에서 관리한다. Runner가 태그를 요구하는 환경이면 프로젝트에 할당된 태그를 확인한다. [브랜치 보호][branch-rules] · [MR 설정][mr-settings] · [기본 양식][templates]

[issue-link]: https://docs.gitlab.com/user/project/merge_requests/creating_merge_requests/#automatic-issue-and-task-closing
[issue-close]: https://docs.gitlab.com/user/project/issues/managing_issues/#closing-issues-automatically
[branch-rules]: https://docs.gitlab.com/user/project/repository/branches/protected/#require-merge-requests
[mr-settings]: https://docs.gitlab.com/user/project/settings/#configure-merge-request-settings-for-a-project
[templates]: https://docs.gitlab.com/user/project/description_templates/#set-a-default-template-for-merge-requests-and-issues
