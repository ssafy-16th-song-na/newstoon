# 회원 인증과 관리

[로컬 확인](#로컬에서-확인하기) · [관리자 회원 API](#관리자-회원-api)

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

[Spring Security 설정](../../backend/src/main/java/io/newstoon/auth/SecurityConfig.java)은 세션 쿠키를 사용하지 않는다. `/api/admin/**`와 `/api/batch/**`는 관리자에게만 허용한다. [배치 이력 조회](admin-console.md#배치-실행-이력), [수동 실행·재실행](admin-console.md#배치-실행-요청), [공지 관리](notices.md)에는 관리자 토큰을 보낸다.

[JWT 발급과 검증](../../backend/src/main/java/io/newstoon/auth/AccessTokens.java)은 단일 로컬 서버를 기준으로 한다. 시작할 때마다 서명 키를 새로 만들고 토큰은 30분 후 만료된다. 각 인증 요청에서 계정의 이용 상태, 토큰 버전과 현재 권한을 다시 확인한다. [회원 이용 정지](#관리자-회원-api) 시 다음 요청부터 기존 토큰은 401 `INVALID_TOKEN`으로 거절한다. 정지 해제 후에도 새로 로그인해야 한다. 서버가 재시작됐거나 계정이 삭제됐거나 발급 당시 권한과 달라지면 기존 토큰을 거절한다. 별도 갱신 토큰이나 서버 측 로그아웃 목록은 없다.

## 관리자 회원 API

[로그인](auth.md)으로 발급받은 관리자 토큰을 `Authorization: Bearer <accessToken>`에 담는다. Spring Boot 기본 주소는 `http://127.0.0.1:8080`이다.

### 화면에서 확인하기

[로컬 실행](../../README.md#로컬-실행)과 [관리자 준비](auth.md#로컬에서-확인하기)를 마친 뒤 `pnpm dev`에서 [회원 관리](http://127.0.0.1:3000/admin/members)를 연다. Spring Boot에서 가입한 테스트 계정을 사용한다. 독자 화면의 Express 가입 데이터는 #15에서 인증을 연동하기 전까지 별도로 관리한다. 관리자 화면은 회원 정보를 브라우저 저장소에 기록하지 않는다.

1. 관리자 계정으로 로그인한다. 상단은 전체 회원 기준이며 목록 건수는 현재 검색 조건 기준이다. 한 페이지에 10명씩 표시한다.
2. 닉네임 또는 이메일을 입력하고 검색 버튼이나 Enter를 누른다. 권한이나 상태를 바꾸면 첫 페이지부터 다시 조회한다. 일치하지 않는 검색어로 빈 결과를 확인한다.
3. 상세에서 회원 ID, 가입 시각과 선호 화풍을 확인한다. 관리자 계정에는 정지·해제 버튼이 없다.
4. 정상 필터에서 테스트용 일반 회원의 이용 정지를 선택해 대상과 영향을 확인한다. 취소하면 상태 변경 요청을 보내지 않는다. 정지를 확인하면 정상 목록에서 빠지고 정지 인원이 늘어난다. 이용 정지 필터에서 같은 회원을 해제해 원래 상태로 되돌린다.
5. 255자를 검색해 입력 오류를 확인한 뒤 초기화한다. 통신 장애로 변경 결과가 불확실하면 목록을 다시 조회한다. 변경 요청을 자동으로 재전송하지 않는다. 인증이 만료되면 관리자 로그인을 다시 진행한다.

`frontend/`의 `pnpm test:members`가 검색, 상세, 상태 전환, 프록시 경로 제한과 오류 처리를 검증한다. [관리자 콘솔의 인증 경계](admin-console.md#인증-경계와-자동-검증)를 공유한다.

### API 경로

| 요청 | 동작 | 성공 응답 |
| --- | --- | --- |
| `GET /api/admin/members` | 회원 검색과 목록 조회 | 200, 아래 페이지 객체 |
| `GET /api/admin/members/{userId}` | 회원 한 명 조회 | 200, 목록의 한 회원과 같은 객체 |
| `PATCH /api/admin/members/{userId}/status` | 일반 회원 이용 정지 또는 해제 | 200, 반영된 회원 객체 |

### 검색과 상세

예를 들어 `GET /api/admin/members?q=reader&role=USER&status=ACTIVE&page=0&size=20`은 닉네임 또는 이메일에 reader가 포함된 정상 일반 회원을 조회한다. 검색 결과는 회원 ID 내림차순이다.

| 조건 | 허용값과 기본값 |
| --- | --- |
| `q` | 앞뒤 공백을 제거한 뒤 최대 254자. 대소문자를 구분하지 않는 부분 검색이며 빈 문자열은 전체다. `%`와 `_`도 문자 그대로 검색한다. |
| `role` | `USER`, `ADMIN`, 기본 `ALL` |
| `status` | `ACTIVE`, `SUSPENDED`, 기본 `ALL` |
| `page` | 0부터 시작하는 페이지 번호. 기본 0 |
| `size` | 1~50. 기본 20 |

```json
{
  "items": [
    {
      "userId": "42",
      "email": "reader@example.org",
      "nickname": "서울 독자",
      "role": "USER",
      "status": "ACTIVE",
      "createdAt": "2026-12-18T10:30:00",
      "preferredStyleKey": null
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "hasNext": false
}
```

`userId`는 문자열, `createdAt`은 서버 로컬 가입 시각이다. 전체 건수는 필터를 적용한 결과이며 빈 페이지는 200과 빈 `items`를 반환한다. Vue에서 검색 조건을 바꾸면 페이지를 0으로 되돌린다. 현재 가입 정보에는 실명이 없으며, 목업의 휴면 상태·권한 편집·활동 통계는 이 API에서 지원하지 않는다.

### 이용 상태 변경

`Content-Type: application/json`으로 아래 두 본문 중 하나만 보낸다. URL의 회원 ID는 목록에서 받은 값을 그대로 쓴다.

| 요청 본문 | 효과 |
| --- | --- |
| `{"status":"SUSPENDED"}` | 변경이 커밋된 뒤 다음 인증 요청부터 기존 토큰을 거절한다. 정지 중 새 로그인도 거절한다. |
| `{"status":"ACTIVE"}` | 정지를 해제한다. 다시 로그인해 새 토큰을 받아야 한다. |

같은 상태를 다시 요청해도 결과는 유지된다. 현재 로그인한 관리자를 포함해 모든 관리자 계정은 상태 변경 대상에서 제외한다. 비회원에게 공개된 피드와 이미지는 토큰 없이 계속 볼 수 있다.

### 오류 처리

오류 본문은 `code`, `message`, `field`로 구성된다.

| HTTP | 코드 | 상황 |
| --- | --- | --- |
| 400 | `INVALID_PARAMETER` | 잘못되거나 중복된 검색 조건, 잘못된 ID 또는 상태 변경 본문 |
| 401 | `AUTH_REQUIRED`, `INVALID_TOKEN`, `TOKEN_EXPIRED` | 인증 누락, 무효화된 토큰 또는 만료 |
| 403 | `ACCESS_DENIED` | 일반 회원의 관리 API 요청 |
| 404 | `MEMBER_NOT_FOUND` | 존재하지 않는 회원의 상세 조회 또는 상태 변경 |
| 409 | `ADMIN_PROTECTED` | 관리자 계정의 상태 변경 시도 |

정지된 회원이 **로그인**할 때는 암호가 올바르면 403 `ACCOUNT_SUSPENDED`를 받는다. 잘못된 암호와 미가입 이메일은 모두 401 `INVALID_CREDENTIALS`로 처리한다.

### DB 반영과 검증

[H2 초기화 SQL](../../backend/src/main/resources/db/schema-h2.sql)이 기존 `users`에 `status`와 `auth_version`을 추가한다. 기존 회원은 `ACTIVE`와 버전 0으로 시작한다. [상태 변경](../../backend/src/main/java/io/newstoon/admin/MemberService.java)은 회원 행을 잠그고 실제로 상태가 달라질 때만 버전을 올린다. [토큰 검증](../../backend/src/main/java/io/newstoon/auth/AccessTokens.java)은 계정 상태, 현재 버전과 권한을 확인한다.

`backend/`에서 `.\mvnw.cmd -B -ntp "-Dtest=MemberApiTest,AuthApiTest,DatabaseLifecycleTest" test`를 실행한다. [회원 API 테스트](../../backend/src/test/java/io/newstoon/admin/MemberApiTest.java)는 임시 회원으로 권한, 검색, 동시 요청과 토큰 무효화를 확인한다. [DB 테스트](../../backend/src/test/java/io/newstoon/persistence/DatabaseLifecycleTest.java)는 기존 회원이 있는 임시 파일에 새 열을 추가하고 재기동 후 정지가 유지되는지 확인한다.
