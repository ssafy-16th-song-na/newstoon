# 회원 인증 API

Spring Boot의 기본 주소는 `http://127.0.0.1:8080`이다. POST와 PATCH 본문은 UTF-8 JSON을 사용한다. [인증 컨트롤러](../../backend/src/main/java/io/newstoon/auth/AuthController.java)와 [통합 테스트](../../backend/src/test/java/io/newstoon/auth/AuthApiTest.java)에서 같은 경로를 확인할 수 있다.

| 요청 | 입력 | 성공 응답 |
| --- | --- | --- |
| `POST /api/auth/signup` | `email`, `nickname`, `password` | 201, 회원 정보. 가입 후 로그인한다. |
| `POST /api/auth/login` | `email`, `password` | 200, 아래 로그인 응답 |
| `GET /api/auth/me` | Bearer 토큰 | 200, 현재 회원 정보 |
| `PATCH /api/auth/me/age-group` | Bearer 토큰, `ageGroup` | 200, 변경된 회원 정보 |
| `GET /api/admin/verify` | 관리자 Bearer 토큰 | 200, `authenticated`가 true이고 `adminEmail`에 관리자 이메일이 담긴다. |

```json
{
  "accessToken": "<발급된 JWT>",
  "tokenType": "Bearer",
  "expiresIn": 1800,
  "user": {
    "userId": "1",
    "email": "reader@example.org",
    "nickname": "독자",
    "role": "USER",
    "preferredStyleKey": null,
    "ageGroup": null
  }
}
```

- 가입과 내 정보 조회는 예시의 `user` 객체만 반환한다. `userId`는 문자열이다.
- 이메일은 앞뒤 공백을 제거하고 소문자로 저장한다. 전체 254자, @ 앞 64자 이내로 입력한다. 닉네임은 앞뒤 공백을 뺀 2~20자다.
- 비밀번호는 앞뒤 공백을 제외하고 8자 이상이어야 한다. BCrypt에 넘기는 원본은 공백을 포함해 UTF-8 72바이트 이하여야 한다. 로그인도 가입과 같은 원본을 전송한다.
- 공개 가입의 권한은 `USER`, 상태는 `ACTIVE`다. 요청에 `role`이나 `status`를 넣으면 거절한다. 별도 관리자 가입 경로나 공통 초기 비밀번호는 없다.

## 내 연령대 선택과 해제

`PATCH /api/auth/me/age-group`은 인증된 본인에게만 적용한다. `Authorization: Bearer <JWT>`와 `Content-Type: application/json`을 사용한다. [통계 기준](statistics/README.md)에 맞춰 아래 값 중 하나를 보낸다.

| 본문 | 저장값 |
| --- | --- |
| `{"ageGroup":"10s"}` | 10대 |
| `{"ageGroup":"20s"}` | 20대 |
| `{"ageGroup":"30s"}` | 30대 |
| `{"ageGroup":"40s"}` | 40대 |
| `{"ageGroup":"50p"}` | 50대 이상 |
| `{"ageGroup":null}` | 선택 해제 |

- 성공하면 변경된 회원 정보 전체를 반환한다. 같은 요청을 반복해도 결과는 같다. 같은 JWT로 내 정보를 다시 조회하거나 재로그인하면 현재 값이 나온다.
- `ageGroup`은 필수 필드다. 빈 객체, 빈 문자열, 구간 외 값, 잘못된 타입, 중복 키, 회원 ID 등 추가 필드는 400 `INVALID_PARAMETER`이며 기존 값을 유지한다. 로그인하지 않았거나 인증이 무효이면 401이다.
- 신규·기존 회원 모두 초기값은 `null`이다. 기존 로컬 H2는 시작 시 `users.age_group` 열을 한 번 추가한다. 연령대는 JWT, 관리자 회원 목록·상세에 담지 않는다. 생년월일도 저장하지 않는다.

### 마이페이지에서 확인하기

1. Spring Boot와 프론트엔드(`pnpm dev`)를 실행한다. 일반 독자로 가입·로그인하고 마이페이지를 연다. 처음에는 ‘선택 안 함’이며 저장 버튼이 비활성화된다.
2. 연령대를 선택하고 저장한다. 릴스로 이동했다가 마이페이지를 다시 열면 `GET /api/auth/me`로 저장한 구간을 확인할 수 있다.
3. ‘선택 안 함’을 저장하면 `PATCH /api/auth/me/age-group`으로 `{"ageGroup":null}`을 전송한다. 다시 로그인해도 미선택으로 표시된다.
4. 조회 실패 시 ‘다시 불러오기’로 재조회한다. 저장 결과가 불확실하면 선택값이 유지되며 ‘다시 저장’으로 재시도한다. 401은 세션을 비우고 로그인을 요청한다.

두 경로는 Express가 독자의 Bearer 토큰으로만 호출한다. 토큰과 선택값은 브라우저의 영구 저장소에 기록하지 않는다. `pnpm dev:feed`의 예시 계정은 별도의 로컬 데이터를 사용한다. 프론트엔드의 `pnpm test:members`로 연령대 상태 전환과 프록시 검증을 함께 실행한다.

## 로컬에서 확인하기

[실행 방법](../../README.md#로컬-실행)에 따라 서버를 켠 뒤 다른 PowerShell 창에서 실행한다. 임의의 테스트 계정 한 건이 현재 DB에 남는다. 다음 명령은 토큰과 암호를 출력하지 않는다.

```powershell
$api = 'http://127.0.0.1:8080/api'
$email = "reader-$([guid]::NewGuid().ToString('N'))@example.org"
$password = [guid]::NewGuid().ToString('N')
$body = @{ email = $email; password = $password; nickname = '시연독자' } | ConvertTo-Json
$login = @{ email = $email; password = $password } | ConvertTo-Json
$null = Invoke-RestMethod -Method Post -Uri "$api/auth/signup" -Body $body -ContentType 'application/json; charset=utf-8'
$session = Invoke-RestMethod -Method Post -Uri "$api/auth/login" -Body $login -ContentType 'application/json; charset=utf-8'
$headers = @{ Authorization = "Bearer $($session.accessToken)" }
Invoke-RestMethod -Uri "$api/auth/me" -Headers $headers
foreach ($value in '20s', '50p', $null) {
    $selection = @{ ageGroup = $value } | ConvertTo-Json
    Invoke-RestMethod -Method Patch -Uri "$api/auth/me/age-group" -Headers $headers -Body $selection -ContentType 'application/json'
    Invoke-RestMethod -Uri "$api/auth/me" -Headers $headers
}
```

일반 회원의 토큰으로 `GET /api/admin/verify`를 호출하면 403이 반환된다. 관리자 성공 경로와 권한 회수까지 확인하려면 `backend/`에서 `.\mvnw.cmd -B -ntp "-Dtest=AuthApiTest" test`를 실행한다. 테스트는 임시 H2에서만 권한을 바꾼다.

로컬 시연 관리자가 필요한 경우 실행 환경(또는 gitignore된 `backend/application-local.yml`)에 `NEWSTOON_ADMIN_EMAIL`과 `NEWSTOON_ADMIN_PASSWORD`(선택: `NEWSTOON_ADMIN_NICKNAME`, 기본값 `관리자`)를 설정한 뒤 서버를 시작하면 해당 이메일이 없을 때 `ADMIN` 계정을 자동 생성한다. 기존 계정의 권한과 암호는 변경하지 않는다. 또는 본인이 가입한 계정의 ID와 이메일을 확인한 뒤 서버를 종료하고 같은 H2 파일에서 해당 행의 `users.role`만 `ADMIN`으로 바꿔 로그인할 수도 있다.

## 프론트엔드 연동과 만료 처리

1. [관리자 콘솔](admin-console.md)은 Express에서 Spring Boot 로그인 API를 호출하고 관리자 권한을 확인한다. 일반 실행에서 Vue 독자 화면은 같은 출처의 Express를 통해 Spring Boot에 가입·로그인한다. 독자 토큰은 탭 메모리에만 유지하며 로그아웃·만료 시 반응과 저장함을 함께 비운다. 기존 Express 가입 계정은 예시 모드에서만 사용하며 자동 이전하지 않는다.
2. 보호 요청에만 `Authorization: Bearer <accessToken>`을 보낸다. 가입·로그인, 공개 피드·상세와 본편 이미지, [공개 공지](notices.md)는 토큰 없이 요청한다. 관리자 로그아웃 시 Express에서 토큰을 제거하고 브라우저 세션 쿠키를 지운다.
3. 인증 오류가 발생하면 `code`를 기준으로 처리한다. 예를 들어 중복 가입은 `{"code":"DUPLICATE_EMAIL","message":"이미 가입된 이메일입니다.","field":"email"}`로 반환된다. 특정 입력 항목과 무관한 경우 `field`는 null이다.

| 상태 | 코드 | 처리 |
| --- | --- | --- |
| 400 | `INVALID_PARAMETER` | 입력 항목 또는 JSON 본문을 확인한다. |
| 409 | `DUPLICATE_EMAIL` | 이메일을 변경하거나 로그인을 안내한다. |
| 401 | `INVALID_CREDENTIALS` | 로그인 입력을 다시 확인한다. 미가입과 암호 불일치는 같은 응답이다. |
| 401 | `AUTH_REQUIRED` | 로그인 화면을 연다. |
| 401 | `TOKEN_EXPIRED`, `INVALID_TOKEN` | 저장한 토큰을 지우고 다시 로그인한다. |
| 403 | `ACCOUNT_SUSPENDED` | 로그인 시 비밀번호가 일치하지만 이용이 정지된 계정이다. 관리자 문의를 안내한다. |
| 403 | `ACCESS_DENIED` | 현재 권한으로 이용할 수 없다고 안내한다. |

[Spring Security 설정](../../backend/src/main/java/io/newstoon/auth/SecurityConfig.java)은 세션 쿠키를 사용하지 않는다. `/api/admin/**`와 `/api/batch/**`는 관리자에게만 허용한다. [배치 이력 조회](batch-executions.md), [수동 실행·재실행](batch-run.md), [공지 관리](notices.md)에는 관리자 토큰을 보낸다.

[JWT 발급과 검증](../../backend/src/main/java/io/newstoon/auth/AccessTokens.java)은 단일 로컬 서버를 기준으로 한다. 시작할 때마다 서명 키를 새로 만들고 토큰은 30분 후 만료된다. 각 인증 요청에서 계정의 이용 상태, 토큰 버전과 현재 권한을 다시 확인한다. [회원 이용 정지](admin-members.md) 시 다음 요청부터 기존 토큰은 401 `INVALID_TOKEN`으로 거절한다. 정지 해제 후에도 새로 로그인해야 한다. 서버가 재시작됐거나 계정이 삭제됐거나 발급 당시 권한과 달라지면 기존 토큰을 거절한다. 별도 갱신 토큰이나 서버 측 로그아웃 목록은 없다.
