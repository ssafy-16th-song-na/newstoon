# 좋아요와 저장함, 댓글

[댓글 API](#한-줄-댓글)

Spring Boot의 [로그인](auth.md) 응답에서 받은 JWT를 `Authorization: Bearer <accessToken>`으로 보낸다. 네 경로 모두 로그인한 회원이 사용한다. 회원은 현재 인증 정보에서, 작품은 경로의 문자열 ID에서 결정한다. 요청 본문이나 쿼리에 회원 ID를 보낼 필요가 없다.

| 요청 | 성공 시 HTTP 200 응답 |
| --- | --- |
| `GET /api/toons/{toonId}/reactions` | 내 좋아요·북마크 상태와 작품의 전체 좋아요 수 |
| `POST /api/toons/{toonId}/like` | 좋아요를 한 번 전환한 뒤의 상태와 수 |
| `POST /api/toons/{toonId}/bookmark` | 북마크를 한 번 전환한 뒤의 상태와 수 |
| `GET /api/users/me/bookmarks` | 내 저장함의 [공개 피드 카드와 페이지 정보](README.md) |

두 POST는 본문 없이 보낸다. 예를 들어 좋아요를 누른 사람이 나를 포함해 세 명이고 내가 이 작품을 저장했다면 상태 조회와 토글 응답의 형태는 다음과 같다.

```json
{
  "toonId": "9007199254740993",
  "liked": true,
  "bookmarked": true,
  "likesCount": 3
}
```

- `toonId`는 64비트 정밀도를 유지하도록 문자열로 다룬다. `likesCount`에는 현재 회원도 포함되므로 화면에서 1을 더하지 않는다.
- 토글은 요청마다 한 번씩 반전된다. 클릭 후 응답을 기다리는 동안 버튼을 잠근다. 연결이 끊겨 성공 여부를 모를 때는 먼저 `GET /api/toons/{toonId}/reactions`로 결과를 확인한다.
- 저장함은 최근에 저장한 작품부터 반환한다. 취소한 뒤 다시 저장하면 맨 앞에 온다. 공개 피드와 같은 `category`, `page`(기본 0), `size`(기본 20, 최대 50)를 쓴다. `items`의 각 카드에는 출처와 대표 이미지가 있다. 재생 시 카드의 `id`로 `GET /api/toons/{toonId}`를 호출한다.
- 공개 조건과 이미지 네 장을 확인한 뒤 건수와 페이지를 계산한다. 공개가 중단된 작품은 숨기며 복구되면 기존 북마크가 다시 보인다. 상태와 저장함 조회는 조회수를 올리지 않는다.

## 실패 응답

오류 본문은 `code`, `message`, `field`를 사용한다. `field`는 특정 입력과 관련이 없으면 `null`이다.

| HTTP | 코드 | 처리 |
| --- | --- | --- |
| 400 | `INVALID_PARAMETER` | 작품 ID 또는 카테고리·페이지 조건을 확인한다. |
| 401 | `AUTH_REQUIRED`, `INVALID_TOKEN`, `TOKEN_EXPIRED` | 로그인 상태와 회원 이용 상태를 확인한다. |
| 404 | `TOON_NOT_FOUND` | 등록되지 않았거나 공개할 수 없는 작품이다. 피드를 갱신한다. |
| 500 | `INTERNAL_ERROR` | 잠시 후 현재 상태를 조회한다. |

## 저장과 동시 요청

[H2 초기화 SQL](../../backend/src/main/resources/db/schema-h2.sql)이 기존 DB에도 `user_like`와 `user_bookmark`를 만든다. 두 테이블 모두 회원과 작품의 조합이 유일하다. [토글 트랜잭션](../../backend/src/main/java/io/newstoon/feed/ReactionService.java)은 첫 반응부터 같은 작품의 변경을 순서대로 처리하기 위해 작품 행을 잠근다. 상태와 좋아요 수를 읽는 도중 실패하면 변경도 롤백한다.

## 화면 확인

1. Spring Boot에 공개본을 등록하고 `frontend/`에서 `pnpm dev`를 실행한다. [릴스](http://127.0.0.1:3000/)에서 비회원으로 좋아요를 누르면 로그인 창이 열린다. 가입이나 로그인 후 같은 기사에서 좋아요와 저장을 누른다.
2. 지면과 릴스에서 같은 기사의 좋아요 수와 저장 표시가 일치하는지 확인한다. 저장함에서 **다시 읽기**를 누르면 검색과 카테고리가 초기화되고 해당 기사의 첫 컷이 열린다.
3. 로그아웃하면 개인 기록이 사라진다. 다시 로그인한 뒤 저장함에서 저장을 해제하고 릴스로 돌아가 좋아요가 유지되는지 확인한다.
4. `pnpm test:reactions`로 연속 클릭과 응답 유실, 만료, 늦게 도착한 다른 계정의 응답, 저장함 다음 페이지와 상세 복귀를 검사한다.

저장함은 50편씩 마지막 페이지까지 조회한다. 내 활동에서 좋아요는 현재 피드에 불러온 기사에 한정해 표시한다. 예전 브라우저 공용 기록은 회원 계정으로 옮기지 않는다.

## 로컬 확인

[사전 제작 자료](../seed-import.md)를 등록한 서버에서 [테스트 계정으로 로그인](auth.md#로컬에서-확인하기)한 뒤 같은 PowerShell 창에서 실행한다. 새 계정이라면 마지막 두 요청이 이번에 추가한 좋아요와 북마크를 취소한다.

```powershell
$toon = (Invoke-RestMethod -Uri "$api/toons?size=1").items | Select-Object -First 1
if (-not $toon) { throw '공개 기사를 먼저 등록하세요.' }
$url = "$api/toons/$($toon.id)"
Invoke-RestMethod -Uri "$url/reactions" -Headers $headers
Invoke-RestMethod -Method Post -Uri "$url/like" -Headers $headers
Invoke-RestMethod -Method Post -Uri "$url/bookmark" -Headers $headers
Invoke-RestMethod -Uri "$api/users/me/bookmarks" -Headers $headers
Invoke-RestMethod -Method Post -Uri "$url/bookmark" -Headers $headers
Invoke-RestMethod -Method Post -Uri "$url/like" -Headers $headers
```

`backend/`에서 `.\mvnw.cmd -B -ntp "-Dtest=ReactionApiTest" test`로 [통합 테스트](../../backend/src/test/java/io/newstoon/seed/ReactionApiTest.java)를 실행한다. 임시 H2와 실제 HTTP 서버에서 회원 격리, 비회원·정지 계정, 동시 요청, 중복 제약, 저장 순서, 공개 조건과 롤백을 확인한다.

## 한 줄 댓글

[Spring Boot](../../backend/src/main/java/io/newstoon/feed/FeedController.java)의 기본 주소는 `http://127.0.0.1:8080`이다. [로그인](auth.md)한 회원은 `Authorization: Bearer <accessToken>`을 보낸다.

| 요청 | 인증 | 성공 결과 |
| --- | --- | --- |
| `GET /api/toons/{toonId}/comments?page=0&size=20` | 선택 | 200, 최신 댓글부터 한 페이지 |
| `POST /api/toons/{toonId}/comments` | 필요 | 201, 새 댓글 객체 한 건 |
| `DELETE /api/comments/{commentId}` | 작성자 본인 | 204, 응답 본문 없음 |

### 조회

[피드](README.md)와 같은 공개 조건을 적용한다. 조회에는 로그인할 필요가 없다. 로그인한 경우 서버가 토큰으로 본인 여부를 계산한다. 비회원에게는 모든 항목의 `isMine`이 `false`다. 유효하지 않은 토큰을 보내면 401을 반환한다.

```json
{
  "items": [
    {
      "id": "9007199254740993",
      "toonId": "42",
      "author": "독자",
      "content": "이 제도는 언제 시작하나요?",
      "createdAt": "2026-12-18T10:30:00",
      "isMine": true
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "hasNext": false
}
```

- `page`는 0부터 시작하며 기본값은 0이다. `size`는 1~50이고 기본값은 20이다. 댓글이 없거나 범위를 벗어난 페이지는 `items`가 빈 배열이다.
- `id`와 `toonId`는 64비트 정수의 정밀도를 보존하도록 문자열로 전달한다. 댓글 ID 내림차순으로 정렬한다. `createdAt`은 로컬 DB의 작성 시각이다.
- `author`는 작성자의 현재 닉네임이다. 이메일이나 회원 ID는 반환하지 않는다. 삭제 버튼 표시에는 `isMine`을 사용하고 본문과 닉네임은 일반 텍스트로 렌더링한다.

### 등록과 삭제

등록할 때는 `Content-Type: application/json`으로 다음 본문을 보낸다.

```json
{ "content": "이 제도는 언제 시작하나요?" }
```

[입력 검사](../../backend/src/main/java/io/newstoon/feed/CommentContent.java)는 앞뒤 공백을 제거한 뒤 유니코드 코드 포인트 기준으로 1~300자를 허용한다. 중간 공백은 보존한다. 줄바꿈·탭 등 제어 문자, 공백이나 서식 문자만 있는 내용, 중복 키, 추가 필드는 거절한다. 등록 응답은 목록의 한 항목과 같은 구조다.

[저장과 삭제](../../backend/src/main/java/io/newstoon/feed/CommentMapper.java)에는 인증된 회원 ID를 사용한다. 삭제는 댓글 ID와 작성자 ID를 모두 대조한다. 기사 공개가 중단되면 조회와 등록은 막히지만, 작성자는 기존 댓글 ID로 자신의 글을 삭제할 수 있다.

| HTTP | 코드 | 발생 조건 |
| --- | --- | --- |
| 400 | `INVALID_PARAMETER` | 잘못된 ID, 페이지 조건, JSON 또는 댓글 내용. `field`에서 해당 항목을 확인한다. |
| 401 | `AUTH_REQUIRED`, `INVALID_TOKEN`, `TOKEN_EXPIRED` | 인증이 필요한 요청에 토큰이 없거나, 제출한 토큰이 유효하지 않다. |
| 403 | `ACCESS_DENIED` | 다른 회원의 댓글 삭제를 시도했다. 기존 댓글은 유지된다. |
| 404 | `TOON_NOT_FOUND` | 조회 또는 등록할 공개 기사가 없다. |
| 404 | `COMMENT_NOT_FOUND` | 삭제하려는 댓글이 없거나 이미 삭제됐다. |

### 로컬 확인

[공개 기사 등록](../seed-import.md)과 [테스트 회원 로그인](auth.md#로컬에서-확인하기)을 마친 뒤 같은 PowerShell 창에서 실행한다. 이 예제는 방금 등록한 댓글만 삭제한다.

```powershell
$toon = (Invoke-RestMethod -Uri "$api/toons?size=1").items | Select-Object -First 1
if (-not $toon) { throw '공개 기사를 먼저 등록하세요.' }
$url = "$api/toons/$($toon.id)/comments"
$body = @{ content = '내용 잘 읽었습니다.' } | ConvertTo-Json
$created = Invoke-RestMethod -Method Post -Uri $url -Headers $headers -Body $body -ContentType 'application/json; charset=utf-8'
(Invoke-RestMethod -Uri $url).items | Select-Object id, author, content, isMine
(Invoke-RestMethod -Uri $url -Headers $headers).items | Select-Object id, author, content, isMine
Invoke-RestMethod -Method Delete -Uri "$api/comments/$($created.id)" -Headers $headers
```

`backend/`에서 `.\mvnw.cmd -B -ntp "-Dtest=CommentApiTest" test`를 실행하면 [HTTP 통합 테스트](../../backend/src/test/java/io/newstoon/seed/CommentApiTest.java)가 임시 H2에서 회원별 권한과 입력 경계, 공개 중단, 페이지 정렬, 동시 등록·삭제를 확인한다.

### 화면 확인

Spring Boot에 공개 기사를 두 편 이상 준비하고 `frontend/`에서 `pnpm dev`를 실행한다. [릴스](http://127.0.0.1:3000/) 오른쪽의 **댓글** 탭을 연다. 예시 기사에서는 예시 댓글만 읽을 수 있다.

1. 비회원으로 기존 댓글을 읽고 삭제 버튼이 없는지 확인한다. **로그인하고 댓글 남기기**를 눌러 다른 독자 계정으로 로그인한다.
2. 줄바꿈이나 301자를 입력하면 등록이 막히고, 유효한 한 줄을 등록하면 입력이 지워지는지 확인한다. 목록과 릴스의 댓글 수는 서버의 전체 건수를 따른다. 20건을 넘으면 **댓글 더 보기**로 다음 페이지를 읽는다.
3. 본인 글에서 휴지통을 누른 뒤 **취소**하면 글이 유지된다. 다시 눌러 **삭제 확인**을 선택하면 삭제 결과가 표시된다. 다른 독자가 쓴 글에는 휴지통이 없어야 한다.
4. 초안을 입력한 뒤 다음 기사로 이동한다. 목록과 초안이 기사마다 구분되고 돌아오면 기존 초안이 남아 있어야 한다.
5. 로컬 테스트 서버를 잠시 중지하고 등록을 시도한다. 오류가 표시되고 입력한 내용이 남는다. 서버를 재시작하고 **목록 다시 불러오기**를 선택한다. 이 버튼은 글을 다시 전송하지 않는다. 서버 재시작으로 기존 인증이 만료되면 다시 로그인한다. 등록 결과가 불분명할 때는 중복 작성을 피하기 위해 목록부터 확인한다.

초안과 목록은 현재 탭의 메모리에만 남는다. 로그아웃, 인증 만료나 새로고침 시 초기화된다. 프로필의 댓글 수는 현재 피드에서 불러온 본인 댓글만 집계한다. `pnpm test:comments`는 서버 없이 입력 제한, 독자 권한, 지연 응답, 오류 복구와 프록시 처리를 검증한다.
