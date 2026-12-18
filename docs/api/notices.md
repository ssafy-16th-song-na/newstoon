# 공지 관리와 홈 조회 API

홈은 `GET /api/notices`로 공지를 가져온다. [관리자 로그인](auth.md)으로 받은 토큰은 관리 경로에만 `Authorization: Bearer <accessToken>`으로 보낸다. 모든 경로는 Spring Boot 기준이다.

## 화면에서 확인하기

1. [로컬 서버와 관리자 계정](admin-console.md#실제-spring-boot-연동)을 준비하고 [공지사항 관리](http://127.0.0.1:3000/admin/notices)를 연다. 다른 탭에서는 [독자 화면](http://127.0.0.1:3000)의 **오늘의 지면**을 연다.
2. 새 공지를 임시저장한다. 관리자 목록에만 보이는지 확인하고 **게시**를 누른다. 홈 목록에서 제목을 확인한 뒤 수정하고 고정한다.
3. 홈은 공개 목록에서 최대 4건을 가져온다. 첫 항목이 고정 공지면 배너로 표시하고, 배너와 중복되지 않는 최대 3건을 홈 목록에 표시한다. 배너를 닫아도 목록에서 읽을 수 있다.
4. 배너에서 상세를 열고 관리자 탭에서 **숨김**을 누른다. 같은 브라우저와 출처에서 `BroadcastChannel`을 지원하면 변경 알림을 받아 해당 본문을 닫고 공개 목록을 갱신한다. 다른 브라우저에서는 탭으로 돌아오거나 화면을 다시 열어 확인한다. 탭에 돌아올 때는 `HEAD`로 공개 여부만 확인하므로 조회수가 늘지 않는다.
5. 관리자 탭에서 다시 게시한 뒤 삭제 확인을 거쳐 삭제한다. 두 목록에서 모두 사라지는지 확인한다. 테스트용으로 작성한 공지만 삭제한다.

`frontend/`에서 `pnpm test:notices`로 조회수 처리, 공개·숨김 전환, 응답 순서, 권한과 프록시 경로를 검증한다.

## 홈과 공지 목록

| 요청 | 결과 |
| --- | --- |
| `GET /api/notices?size=1` | 첫 번째 항목의 `isPinned`가 true이면 홈 배너로 사용한다. 항목이 없거나 false이면 배너를 표시하지 않는다. |
| `GET /api/notices` | 공개 공지 목록과 검색 조건에 맞는 전체 건수 |
| `GET /api/notices/{noticeId}` | 공개된 공지 한 건. 상세를 열 때 조회수가 한 번 증가한다. |

공개 경로는 관리자 토큰을 보내도 `PUBLISHED`만 조회한다. 숨긴 공지와 존재하지 않는 공지는 모두 404 `NOTICE_NOT_FOUND`다. 목록, HEAD 요청, 관리자 상세와 실패한 요청은 조회수를 올리지 않는다. 상세 열람 횟수에는 같은 이용자의 반복 조회도 포함된다.

```json
{
  "items": [
    {
      "id": "12",
      "category": "MAINTENANCE",
      "categoryLabel": "점검",
      "title": "새벽 점검 안내",
      "content": "오전 2시부터 20분 동안 로그인이 중단됩니다.",
      "author": "운영팀",
      "isPinned": true,
      "status": "PUBLISHED",
      "views": 0,
      "createdAt": "2026-12-18T10:00:00",
      "updatedAt": "2026-12-18T10:30:00"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "hasNext": false
}
```

- `id`는 문자열이다. 시각은 서버 로컬 기준이다. 상세·작성·수정 응답은 위 `items` 안의 객체 하나와 같은 형태다.
- 고정 공지가 먼저 오고, 같은 그룹에서는 작성 시각과 ID 내림차순으로 정렬한다. 여러 건을 고정하면 가장 최근에 작성된 공개 고정 공지가 홈 첫 항목이다.
- `q`는 제목·본문·작성자 부분 검색이다. 영문 대소문자를 구분하지 않는다. 앞뒤 공백을 제외하고 최대 200자이며 `%`와 `_`는 문자 그대로 찾는다.
- `category`는 `ALL`(기본), `SERVICE`(서비스), `UPDATE`(업데이트), `MAINTENANCE`(점검), `POLICY`(정책) 중 하나다.
- `page`는 0부터, `size`는 1~50이고 기본값은 각각 0, 20이다. 빈 페이지는 200과 빈 `items`를 반환한다.
- 상세에서 404를 받으면 화면에 남은 본문을 닫고 목록과 배너를 다시 불러온다. Vue에서는 본문을 일반 텍스트로 표시한다.

## 관리자 작업

| 요청 | 결과 |
| --- | --- |
| `GET /api/admin/notices` | 위 검색 조건에 `status=ALL`(기본), `DRAFT`, `PUBLISHED` 필터를 추가로 지원한다. |
| `GET /api/admin/notices/{noticeId}` | 숨긴 공지까지 포함한 상세 조회 |
| `POST /api/admin/notices` | 201과 작성한 공지. `Location`에 관리 상세 경로를 반환한다. |
| `PUT /api/admin/notices/{noticeId}` | 제목과 본문을 수정한다. 생략한 분류·작성자·고정 여부·공개 상태는 유지한다. |
| `PATCH /api/admin/notices/{noticeId}/status` | `{"status":"PUBLISHED"}`로 공개하고 `{"status":"DRAFT"}`로 숨긴다. |
| `PATCH /api/admin/notices/{noticeId}/pin` | `{"isPinned":true}`로 고정하고 false로 해제한다. 공개 상태는 바뀌지 않는다. |
| `DELETE /api/admin/notices/{noticeId}` | 204와 빈 본문. 행을 삭제하므로 다시 게시하려면 숨김을 사용한다. |

작성·수정 요청은 `Content-Type: application/json`으로 보낸다. 아래 예시는 고정할 공지를 비공개로 저장한다.

```json
{
  "title": "새벽 점검 안내",
  "content": "오전 2시부터 20분 동안 로그인이 중단됩니다.",
  "category": "MAINTENANCE",
  "author": "운영팀",
  "isPinned": true,
  "status": "DRAFT"
}
```

제목은 1~200자, 본문은 1~10,000자다. 앞뒤 공백을 제거하고 본문 안의 줄바꿈은 유지한다. 작성자 표시명은 1~50자다. 작성 시 선택 필드의 기본값은 서비스, 운영팀, 고정 안 함, 임시저장이다. `categoryLabel`은 서버가 분류 코드로 결정한다. 기존 편집 폼에서 함께 보낼 경우 코드와 일치해야 한다. ID·조회수·시각은 서버가 관리한다.

## 오류와 검증

| HTTP | 코드 | 처리 |
| --- | --- | --- |
| 400 | `INVALID_PARAMETER` | ID, 필터, 중복 필드, 값의 자료형을 확인한다. 공개 목록에는 상태 필터를 보내지 않는다. |
| 401 | `AUTH_REQUIRED`, `TOKEN_EXPIRED`, `INVALID_TOKEN` | 관리자는 다시 로그인한다. 홈에서는 토큰을 생략한다. |
| 403 | `ACCESS_DENIED` | 일반 회원은 관리자 경로를 사용할 수 없다. |
| 404 | `NOTICE_NOT_FOUND` | 현재 경로에서 조회할 수 없는 공지다. |

[초기화 SQL](../../backend/src/main/resources/db/schema-h2.sql)이 로컬 H2에 공지 테이블과 정렬용 인덱스를 추가한다. Vue 목업이나 브라우저 저장소의 공지는 자동 등록하지 않는다.

`backend/`에서 `.\mvnw.cmd -B -ntp "-Dtest=NoticeApiTest" test`를 실행한다. [HTTP 통합 테스트](../../backend/src/test/java/io/newstoon/notice/NoticeApiTest.java)는 임시 파일 DB에서 권한, 공개 전환, 검색과 고정 순서, 동시 조회, 삭제와 재기동을 검증한다.
