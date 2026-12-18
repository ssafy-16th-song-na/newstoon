# 관리자 회원 API

[로그인](auth.md)으로 발급받은 관리자 토큰을 `Authorization: Bearer <accessToken>`에 담는다. Spring Boot 기본 주소는 `http://127.0.0.1:8080`이다.

## 화면에서 확인하기

[로컬 실행](../../README.md#로컬-실행)과 [관리자 준비](auth.md#로컬에서-확인하기)를 마친 뒤 `pnpm dev`에서 [회원 관리](http://127.0.0.1:3000/admin/members)를 연다. Spring Boot에서 가입한 테스트 계정을 사용한다. 독자 화면의 Express 가입 데이터는 #15에서 인증을 연동하기 전까지 별도로 관리한다. 관리자 화면은 회원 정보를 브라우저 저장소에 기록하지 않는다.

1. 관리자 계정으로 로그인한다. 상단은 전체 회원 기준이며 목록 건수는 현재 검색 조건 기준이다. 한 페이지에 10명씩 표시한다.
2. 닉네임 또는 이메일을 입력하고 검색 버튼이나 Enter를 누른다. 권한이나 상태를 바꾸면 첫 페이지부터 다시 조회한다. 일치하지 않는 검색어로 빈 결과를 확인한다.
3. 상세에서 회원 ID, 가입 시각과 선호 화풍을 확인한다. 관리자 계정에는 정지·해제 버튼이 없다.
4. 정상 필터에서 테스트용 일반 회원의 이용 정지를 선택해 대상과 영향을 확인한다. 취소하면 상태 변경 요청을 보내지 않는다. 정지를 확인하면 정상 목록에서 빠지고 정지 인원이 늘어난다. 이용 정지 필터에서 같은 회원을 해제해 원래 상태로 되돌린다.
5. 255자를 검색해 입력 오류를 확인한 뒤 초기화한다. 통신 장애로 변경 결과가 불확실하면 목록을 다시 조회한다. 변경 요청을 자동으로 재전송하지 않는다. 인증이 만료되면 관리자 로그인을 다시 진행한다.

`frontend/`의 `pnpm test:members`가 검색, 상세, 상태 전환, 프록시 경로 제한과 오류 처리를 검증한다. [관리자 콘솔의 인증 경계](admin-console.md#인증-경계와-자동-검증)를 공유한다.

## API 경로

| 요청 | 동작 | 성공 응답 |
| --- | --- | --- |
| `GET /api/admin/members` | 회원 검색과 목록 조회 | 200, 아래 페이지 객체 |
| `GET /api/admin/members/{userId}` | 회원 한 명 조회 | 200, 목록의 한 회원과 같은 객체 |
| `PATCH /api/admin/members/{userId}/status` | 일반 회원 이용 정지 또는 해제 | 200, 반영된 회원 객체 |

## 검색과 상세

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

## 이용 상태 변경

`Content-Type: application/json`으로 아래 두 본문 중 하나만 보낸다. URL의 회원 ID는 목록에서 받은 값을 그대로 쓴다.

| 요청 본문 | 효과 |
| --- | --- |
| `{"status":"SUSPENDED"}` | 변경이 커밋된 뒤 다음 인증 요청부터 기존 토큰을 거절한다. 정지 중 새 로그인도 거절한다. |
| `{"status":"ACTIVE"}` | 정지를 해제한다. 다시 로그인해 새 토큰을 받아야 한다. |

같은 상태를 다시 요청해도 결과는 유지된다. 현재 로그인한 관리자를 포함해 모든 관리자 계정은 상태 변경 대상에서 제외한다. 비회원에게 공개된 피드와 이미지는 토큰 없이 계속 볼 수 있다.

## 오류 처리

오류 본문은 `code`, `message`, `field`로 구성된다.

| HTTP | 코드 | 상황 |
| --- | --- | --- |
| 400 | `INVALID_PARAMETER` | 잘못되거나 중복된 검색 조건, 잘못된 ID 또는 상태 변경 본문 |
| 401 | `AUTH_REQUIRED`, `INVALID_TOKEN`, `TOKEN_EXPIRED` | 인증 누락, 무효화된 토큰 또는 만료 |
| 403 | `ACCESS_DENIED` | 일반 회원의 관리 API 요청 |
| 404 | `MEMBER_NOT_FOUND` | 존재하지 않는 회원의 상세 조회 또는 상태 변경 |
| 409 | `ADMIN_PROTECTED` | 관리자 계정의 상태 변경 시도 |

정지된 회원이 **로그인**할 때는 암호가 올바르면 403 `ACCOUNT_SUSPENDED`를 받는다. 잘못된 암호와 미가입 이메일은 모두 401 `INVALID_CREDENTIALS`로 처리한다.

## DB 반영과 검증

[H2 초기화 SQL](../../backend/src/main/resources/db/schema-h2.sql)이 기존 `users`에 `status`와 `auth_version`을 추가한다. 기존 회원은 `ACTIVE`와 버전 0으로 시작한다. [상태 변경](../../backend/src/main/java/io/newstoon/admin/MemberService.java)은 회원 행을 잠그고 실제로 상태가 달라질 때만 버전을 올린다. [토큰 검증](../../backend/src/main/java/io/newstoon/auth/AccessTokens.java)은 계정 상태, 현재 버전과 권한을 확인한다.

`backend/`에서 `.\mvnw.cmd -B -ntp "-Dtest=MemberApiTest,AuthApiTest,DatabaseLifecycleTest" test`를 실행한다. [회원 API 테스트](../../backend/src/test/java/io/newstoon/admin/MemberApiTest.java)는 임시 회원으로 권한, 검색, 동시 요청과 토큰 무효화를 확인한다. [DB 테스트](../../backend/src/test/java/io/newstoon/persistence/DatabaseLifecycleTest.java)는 기존 회원이 있는 임시 파일에 새 열을 추가하고 재기동 후 정지가 유지되는지 확인한다.
