# NewsToon 팀 자료 11편과 EC2 이미지 서버

이 패키지는 이미 PostgreSQL 스키마를 갖춘 EC2 한 대에서 실행합니다. 실행 전까지 운영 환경은 바뀌지 않습니다. AWS 보안 그룹, PostgreSQL 컨테이너, TLS 인증서 및 프록시를 자동으로 수정하지 않습니다.

## 저장 구조

| 항목 | 위치 또는 역할 |
| --- | --- |
| 원본 JPEG | EC2 호스트의 `/srv/newstoon/uploads/images/toons/<UUID>/01.jpg`부터 `04.jpg`까지 |
| 컨테이너의 업로드 루트 | `/app/uploads`에 호스트 디렉터리를 마운트 |
| 기본 컷 | `newstoon_cut.image_url`에 `/images/toons/<UUID>/01.jpg` 형식으로 기록 |
| 추가 화풍 | `newstoon_variant.generation_id`와 `cuts_json`의 `/images/variants/<UUID>/01.jpg`로 조회. 실제 파일도 `images/toons` 아래에 저장 |
| 로컬 PC | 기존 API가 DB를 읽고 EC2의 공개 이미지 API를 HTTPS로 호출. 브라우저는 같은 로컬 API 경로를 사용 |

DB와 업로드 폴더를 한 세트로 백업하세요. 등록할 때 새 UUID가 생성되어 입력 ZIP의 폴더명과 다를 수 있습니다. DB만 복원한 뒤 ZIP을 직접 풀면 이미지가 연결되지 않을 수 있습니다.

## 1. EC2에서 한 번만 등록

배포 ZIP 전체를 EC2의 새 폴더에 풀고 그 폴더에서 실행합니다. 기존 11편 이미지 ZIP은 패키지 안에서 압축 상태로 유지하세요.

- Docker가 동작하는 Linux와 호스트의 `127.0.0.1:5432/newstoon`이 필요합니다. DB와 계정은 모두 `newstoon`입니다. 스키마와 Spring Batch 테이블이 이미 있어야 합니다.
- `/etc/newstoon/postgres_password`는 기존 파일을 읽기 전용으로 사용합니다. 실행 UID와 GID는 해당 파일의 소유자를 따릅니다. 루트 소유 파일이면 스크립트는 중단합니다. 파일 내용을 터미널에 출력하지 마세요.
- 실행 UID가 패키지를 읽고 `/srv/newstoon/uploads`에 쓸 수 있어야 합니다. 이 경로에 기존 파일이 있다면 같은 DB와 짝이 맞는지 확인하세요. 등록 중에는 다른 배치와 쓰기 서버를 중지하세요.
- 처음에는 Docker Hub에서 Java 21과 검증용 Node 24 이미지를 받습니다. 키 발급과 외부 AI 호출은 필요 없습니다.

```sh
bash manage.sh check
sudo bash manage.sh seed
sudo bash manage.sh start
sudo docker logs --tail 15 newstoon-media
```

`seed`는 ZIP 해시를 확인하고 기사 11편, 기본 44컷, 화풍 21세트 84컷, 근거 문서 13건을 한 트랜잭션으로 등록합니다. 오류 시 이번 트랜잭션에서 만든 폴더를 회수합니다. 정상 상태에서 재등록하면 신규 건수는 모두 0입니다. `start`는 서버를 127.0.0.1의 8191번에만 바인딩합니다. 같은 폴더를 사용하는 기존 NewsToon 백엔드가 있다면 별도 서버를 띄우지 않고 기존 백엔드의 이미지 경로를 사용할 수도 있습니다.

서버 기동 후 다음 검사를 실행합니다. 이 명령은 기본 8191 포트용입니다.

```sh
sudo bash manage.sh verify
```

기대 결과는 국내 5편, 해외 6편, 128컷의 SHA-256 일치와 추천 질문 24건입니다. 서비스는 `sudo docker stop newstoon-media`와 `sudo docker start newstoon-media`로 정지 및 재시작합니다. 서버는 재시작해도 호스트 디렉터리와 DB를 그대로 사용합니다.

## 2. 공개 이미지 API만 HTTPS로 전달

실제 HTTPS 도메인과 신뢰할 수 있는 인증서를 준비한 뒤 기존 프록시의 해당 사이트에서 아래 두 경로의 GET과 HEAD만 원본 서버에 전달합니다. 기존 설정을 통째로 교체하지 마세요. 호스트에서 실행하는 Caddy의 예시입니다.

```caddyfile
@newsToonImages {
    method GET HEAD
    path /images/toons/* /images/variants/*
}
handle @newsToonImages {
    reverse_proxy 127.0.0.1:8191 {
        header_up -Authorization
        header_up -Cookie
    }
}
```

프록시가 별도 컨테이너라면 위 루프백 주소는 해당 컨테이너를 가리킵니다. 원본 서버에 도달 가능한 내부 주소로 조정하세요. 폴더 전체를 정적으로 노출하지 마세요. 원본 서버가 게시 여부와 네 컷의 유효성을 확인합니다. 개인 화풍은 원본 서버에 로그인한 소유자만 볼 수 있으며 이 공개 경로로 중계하지 않습니다. 리다이렉트와 이미지 변환을 끄고 JPEG의 Content-Type과 Content-Length를 보존하세요.

## 3. PC에서 같은 이미지 사용

수정된 프로젝트의 `backend/config/application-pg-remote.yml`에 다음 한 줄을 추가합니다. 예시 도메인은 실제 주소로 교체하고 경로는 붙이지 않습니다. EC2 원본 서버 자체에는 이 값을 지정하지 마세요.

```yaml
NEWSTOON_MEDIA_ORIGIN: "https://media.example.org"
```

기존 `postgres,pg-remote` 프로필로 로컬 백엔드를 다시 실행합니다. DB는 기존 8080 TLS 연결을 유지합니다. 로컬 개발 포트가 8000이면 프로젝트 루트에서 `node scripts/seed.mjs verify --port 8000`으로 확인합니다. 로컬 PC에 별도의 이미지 ZIP이나 업로드 폴더는 필요 없습니다.

원본 주소가 설정되면 PC는 공개 이미지 읽기 전용입니다. 새 이미지 생성·게시 작업은 EC2에서 실행하세요. H2 및 원본 주소를 설정하지 않은 실행 환경은 로컬 파일 방식을 유지합니다. 원본 서버로 연결되지 않으면 HTTPS 도메인, 인증서, 프록시 경로와 서버 로그를 먼저 확인하세요.
