# 좋아요와 내 저장함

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
