# NewsToon 운영 배포

## 실행 조건

- MR은 브랜치·제목, Maven verify, 프론트 lint/test/build, 두 이미지의 빌드만 검사한다. AWS 토큰 없이 push를 생략한다.
- 보호된 main에 push하면 같은 검증과 AWS 사전 점검 후 두 이미지를 ECR에 게시하고 production을 자동 배포한다. 단일 PC의 Docker Runner가 켜져 있어야 한다. CI에 Docker 소켓이나 장기 AWS 키를 연결하지 않는다.
- OIDC 발급자는 git.example.invalid, 대상은 sts.amazonaws.com, 신뢰하는 sub는 이 프로젝트의 main 브랜치로 제한한다. 역할 DeploymentRoleExample은 두 ECR 저장소에 게시하고 지정한 인스턴스에서 고정된 점검·배포 문서만 실행한다. EC2는 SSM 기본 관리 역할에서 상속된 환경을 비우고 인스턴스 프로파일을 확인한 뒤 이미지를 읽는다.
- 배포 문서는 Example-Deploy-Disabled 버전 1이다. SSM schemaVersion 2.2의 aws:runShellScript에 deploy.sh 전체를 넣고 제한 시간 780초를 설정한다. 두 String 매개변수 Release와 Pipeline은 ENV_VAR 보간과 각각 `^[0-9a-f]{40}$`, `^[1-9][0-9]{0,15}$` 패턴을 쓴다. 스크립트를 바꿀 때는 관리자가 새 이름의 문서를 등록해 원문을 대조하고 IAM 허용 목록과 CI 호출을 함께 교체한다. 저장소 수정만으로 운영 명령은 바뀌지 않는다.

## 배포와 복구

1. api와 web은 호스트 루프백을 사용한다. 기존 Caddy와 PostgreSQL, 비밀번호 파일, 업로드 디렉터리를 유지한다. SQL 초기화와 시작 시 배치 복구는 끈다. 배포 검증은 외부 AI를 호출하지 않는다. 신규 스키마가 필요한 변경은 호환 가능한 DB 변경을 별도로 먼저 검토한다.
2. /opt/newstoon/delivery에서 파일 잠금과 파이프라인 번호로 중복·역순 실행을 막는다. 여유 디스크 3GiB, HTTPS 홈, 기사·공지 첫 50건과 총수, 대표 JPG 한 장, 관리자 Origin을 확인한다. Compose 2.40.3 체크섬과 두 이미지의 커밋 표시를 검사한다.
3. DB 백업 전과 전환 직전에 진행 중인 배치가 있으면 중단한다. 배치가 끝나면 해당 배포 작업을 재시도한다. backups에 pg_dump를 저장하고 pg_restore --list가 성공하면 기존 앱 두 개를 정지한다. 메모리 제약으로 새 앱 기동 중 짧은 중단이 있다. 정상 응답과 전환 전 데이터 지문이 일치해야 current를 갱신한다. 조회수는 비교에서 제외한다. 그 사이 콘텐츠가 바뀌어도 검증이 실패할 수 있다.
4. 전환 후 검사 실패 시 새 Compose 프로젝트만 내리고 직전 컨테이너를 다시 시작해 같은 검사를 수행한다. DB 자동 복구는 하지 않는다. 명령 시간 초과나 강제 종료 시 SSM 실행 이력과 docker ps -a, current 및 previous를 먼저 대조한다. 실패한 새 프로젝트만 정확한 이름으로 중지한 후 직전 API와 web ID를 docker start로 기동한다. PostgreSQL과 Caddy는 중지하지 않는다.
5. 정상 배포 후 코드 복구는 revert MR로 진행한다. 같은 태그는 덮어쓰지 않는다. 과거 파이프라인 재실행은 차단한다. 운영자가 디스크, ECR 용량과 스캔 결과를 확인하고 기존 백업·이미지·중지된 컨테이너의 보관 기간을 관리한다. DB 덤프는 운영 호스트에만 저장하므로 별도 장애 복구용 백업이 필요하다.

## 운영 GMS 설정 유지

- 시드니 NewsToon 호스트의 `/etc/newstoon/application-generation.yml`은 root:999 소유, 권한 0440인 비밀 파일이다. [설정 양식](../../backend/config/application-secrets.example.yml)을 기준으로 GMS 및 공공데이터 키와 대본·이미지 설정을 준비한다. 관리자 계정과 DB 비밀번호는 이 파일에 넣지 않는다. 실제 값은 저장소, CI 변수, SSM 문서, 로그에 남기지 않는다.
- [generation.yml](generation.yml)은 비밀값이 없는 Compose 추가 설정이다. 서버 위치는 `/etc/newstoon/generation.yml`이고 소유자는 root, 권한은 0600이다. 변경 시 LF 형식의 SHA-256을 `deploy.sh`와 대조하고 새 배포 문서와 서버 파일을 함께 갱신한다. 운영 문서는 두 파일 중 하나라도 누락되면 기존 서비스를 유지하고 실패한다.
- API만 비밀 파일을 읽기 전용으로 연결하고 `/srv/newstoon/uploads`에 쓴다. UID 999가 `.staging`, `mock`, `images/toons`에 쓸 수 있어야 하고 임시 경로와 게시 경로는 같은 파일시스템에 둔다. GMS는 관리자 배치 1회당 기사 1편, 본편 4컷으로 제한한다. 운영 환경에서는 기사 질문도 GMS를 사용한다. 비회원 질문도 팀 크레딧을 소모할 수 있다.
- 배포 후와 동일 커밋 재실행 때 컨테이너의 GMS 플래그, 파일 마운트와 쓰기 권한을 확인한다. 새 컨테이너 검증 실패 시 이전 컨테이너를 재시작하고 설정도 다시 검사한다. `Generation verified` 로그와 관리자 화면의 GMS 선택 가능 여부로 확인한다. 실제 생성은 비용이 발생할 수 있다.
- CI 역할의 `NewsToonSSM`은 `Example-Readiness-Disabled`과 `Example-Deploy-Disabled` 및 지정된 인스턴스만 허용한다. v3까지는 외부 채팅이 꺼지므로 예전 파이프라인의 배포 작업을 재사용하지 않는다.
- v4는 기존 v3 또는 v4 해시와 일치하는 Compose 파일만 허용한다. 첫 전환 때 릴리스 복사본에서 채팅을 켜고 v4 해시를 확인한다. `NEWSTOON_CHAT_ENABLED` 환경변수가 비밀 YAML의 기본값보다 우선한다. 키와 모델은 서버 파일에서 읽는다.
- 공개 추천 질문 GET 응답의 `X-NewsToon-Chat-Mode`가 `GMS`인지 매 배포마다 확인한다. 확인이 끝나면 서버의 Compose 파일을 v4로 교체한다. 검사 실패 시 이전 컨테이너의 채팅 모드를 기준으로 복구를 점검한다. 자동 배포는 모델에 질문을 보내지 않는다.
