# API 명세: 기술 블로그 서비스

요구사항은 [`requirements.md`](requirements.md), 설계 근거는 [`design-notes.md`](design-notes.md), 인수 조건은 [`tech-blog-service/spec.md`](tech-blog-service/spec.md)에 있습니다.

- Base URL: `http://localhost:8080`
- 요청·응답 형식: `application/json`
- ID: DB에는 `BIGINT`, API에서는 TSID 문자열 13자 (예: `0K3QYH1N6A8ZP`)
- 시각: ISO-8601 UTC (예: `2026-12-12T03:00:00Z`)

## 회원 식별

- 회원은 요청 헤더 `X-Member-Id: <회원 TSID>`로 식별합니다. 헤더가 없으면 비회원입니다.
- 회원가입·로그인 API는 없습니다. 회원은 `members` 테이블에 미리 넣습니다. 실제 인증은 이번 범위 밖입니다.
- 회원 전용 API를 헤더 없이 부르면 `401`입니다.

## 목록

| 메서드 | 경로 | 설명 | 회원 전용 |
|---|---|---|---|
| `GET` | `/posts` | 목록·검색 (첫 화면, 마이페이지 포함) | 아니요 |
| `GET` | `/posts/{id}` | 글 상세 (회원이면 조회수 집계) | 아니요 |
| `POST` | `/posts` | 글 작성 | 예 |
| `PUT` | `/posts/{id}` | 글 수정 (본인 글만) | 예 |
| `DELETE` | `/posts/{id}` | 글 삭제, 소프트 삭제 (본인 글만) | 예 |
| `POST` | `/posts/{id}/likes` | 좋아요 | 예 |
| `DELETE` | `/posts/{id}/likes` | 좋아요 취소 | 예 |
| `POST` | `/images/upload-url` | 사진 업로드 URL 발급 | 예 |

## 오류 응답

모든 오류는 같은 본문을 씁니다.

```json
{ "code": "BAD_REQUEST", "message": "태그는 최대 5개입니다." }
```

| 상태 | `code` | 상황 |
|---|---|---|
| `400` | `BAD_REQUEST` | 입력 검증 실패, 파라미터 조합 오류, 존재하지 않는 사진 키, TSID 형식 오류 |
| `401` | `UNAUTHORIZED` | 회원 전용 API를 `X-Member-Id` 없이 호출 |
| `403` | `FORBIDDEN` | 다른 사람 글 수정·삭제 |
| `404` | `NOT_FOUND` | 글이 없거나 삭제됨 |

---

## GET /posts

첫 화면 목록과 검색을 함께 처리합니다. 한 번에 12개를 돌려줍니다.

### 첫 요청 파라미터

| 축 | 파라미터 | 값 | 기본값 |
|---|---|---|---|
| 검색 | `searchType` | `TITLE`, `CONTENT`, `TITLE_CONTENT`, `AUTHOR`, `TAG` | 없음 (첫 화면) |
| 검색 | `keyword` | 검색어 | 없음 |
| 필터 | `period` | `ALL`, `YEAR`(365일), `WEEK`(7일), `HOUR`(1시간) | `ALL` |
| 정렬 | `sort` | `LATEST`, `LIKES` | `LATEST` |

- `searchType`과 `keyword`는 함께 보내거나 함께 빼야 합니다. 하나만 오면 `400`입니다.
- `keyword`는 양옆 공백을 지운 뒤 1자 이상이어야 합니다. `TITLE`, `CONTENT`, `TITLE_CONTENT`는 2자 이상입니다.
- 마이페이지의 내 글 목록은 `searchType=AUTHOR&keyword=<내 이름>`으로 조회합니다.

| `searchType` | 찾는 기준 |
|---|---|
| `TITLE`, `CONTENT`, `TITLE_CONTENT` | 해당 필드에 검색어가 일부라도 들어 있는 글. 최신 글부터 1만 행 구간 단위로 찾습니다 |
| `AUTHOR` | 작성자 이름이 정확히 같은 글 |
| `TAG` | 태그가 정확히 같은 글 (검색어를 소문자로 바꾸고 양옆 공백을 지운 뒤 비교) |

### 다음 페이지

```text
GET /posts?cursor=<이전 응답의 nextCursor>
```

- `cursor`가 오면 다른 파라미터는 받지 않습니다. 함께 오면 `400`입니다. 조건은 Cursor 안에 들어 있습니다.
- Cursor는 서버가 서명한 문자열입니다. 클라이언트는 내용을 해석하거나 바꾸지 않습니다.
- Cursor는 발급 후 30분 동안 유효합니다. 페이지를 받을 때마다 새 Cursor가 발급되므로 30분 안에 계속 스크롤하면 끊기지 않습니다.

### 응답 `200 OK`

```json
{
  "items": [
    {
      "id": "0K3QYH1N6A8ZP",
      "title": "MySQL 인덱스 정리",
      "author": "swyang",
      "thumbnailUrl": "https://images.local/posts/0K3QYH1N6A8ZP/1.png",
      "likeCount": 38,
      "viewCount": 120,
      "createdAt": "2026-12-12T03:00:00Z"
    }
  ],
  "nextCursor": "eyJ...signature",
  "hasNext": true,
  "needMoreSearch": false,
  "searchedUntil": null,
  "reset": false
}
```

| 필드 | 설명 |
|---|---|
| `items` | 최대 12개. 삭제된 글은 들어가지 않습니다. `thumbnailUrl`은 사진이 없으면 `null`입니다 |
| `nextCursor` | 다음 페이지 Cursor. `hasNext`가 `false`면 `null` |
| `hasNext` | 더 받을 결과가 있는지 |
| `needMoreSearch` | 제목·내용 검색이 현재 구간(최신부터 1만 행)을 다 찾았고 더 이전 글이 남았는지. `true`면 화면에 "더 이전 글에서 찾기" 버튼을 보여주고, 누르면 `nextCursor`로 다음 구간 하나를 찾습니다 |
| `searchedUntil` | 제목·내용 검색에서 지금까지 찾은 범위의 가장 오래된 작성 시각. "~까지 찾았습니다" 표시에 씁니다. 다른 경우 `null` |
| `reset` | `true`면 Cursor가 잘못됐거나 만료돼 첫 페이지를 다시 준 것입니다. 클라이언트는 목록을 비우고 다시 그립니다 |

### 정렬과 범위

| 경우 | 최신순 | 좋아요순 |
|---|---|---|
| 첫 화면, 작성자·태그 검색 | 작성 시각 내림차순 | 좋아요 수 내림차순, 같으면 최신순 |
| 제목·내용 검색 | 작성 시각 내림차순 | 지금 찾고 있는 1만 행 구간 안에서 좋아요 수 내림차순 |

- 정렬, 기간, 검색어 중 하나라도 바꾸면 새 첫 요청으로 보냅니다.
- 첫 요청 뒤에 올라온 글은 같은 Cursor 흐름에 섞이지 않습니다. 새로고침하면 보입니다.

### 예시

```bash
curl 'http://localhost:8080/posts?searchType=TAG&keyword=Java&period=WEEK&sort=LIKES'
curl 'http://localhost:8080/posts?cursor=eyJ...signature'
```

## GET `/posts/{id}`

글 상세를 조회합니다. 회원(`X-Member-Id` 있음)이 조회하면 같은 글은 KST 날짜당 한 번만 조회수를 올립니다. 비회원 조회는 세지 않습니다.

**응답 `200 OK`**

```json
{
  "id": "0K3QYH1N6A8ZP",
  "title": "MySQL 인덱스 정리",
  "content": "## B-tree\n...",
  "author": "swyang",
  "tags": ["mysql", "index"],
  "imageUrls": ["https://images.local/posts/0K3QYH1N6A8ZP/1.png"],
  "thumbnailUrl": "https://images.local/posts/0K3QYH1N6A8ZP/1.png",
  "likeCount": 38,
  "viewCount": 121,
  "createdAt": "2026-12-12T03:00:00Z",
  "updatedAt": "2026-12-12T03:00:00Z"
}
```

- 삭제된 글이면 `404`입니다.

## POST /images/upload-url

사진을 올릴 URL을 발급합니다. 클라이언트는 받은 `uploadUrl`로 저장소에 직접 올리고, 글 작성·수정 때 `fileKey`를 보냅니다.

**요청 본문**

```json
{ "contentType": "image/png", "size": 524288 }
```

| 필드 | 제약 |
|---|---|
| `contentType` | `image/jpeg`, `image/png`, `image/gif`, `image/webp` 중 하나 |
| `size` | 바이트 단위, 1 이상 15MB(15,728,640) 이하 |

**응답 `200 OK`**

```json
{ "fileKey": "images/0K3QYH1N6A8ZP.png", "uploadUrl": "https://images.local/upload/images/0K3QYH1N6A8ZP.png?signature=..." }
```

- 발급된 사진이 24시간 안에 글에 연결되지 않으면 정리 배치가 지웁니다.

## POST /posts

**요청 본문**

```json
{
  "title": "MySQL 인덱스 정리",
  "content": "## B-tree\n...",
  "tags": ["MySQL", " index "],
  "imageKeys": ["images/0K3QYH1N6A8ZP.png"],
  "thumbnailKey": null
}
```

| 필드 | 제약 |
|---|---|
| `title` | 필수, 공백 불가, 최대 200자 |
| `content` | 필수, 공백 불가. Markdown·HTML 문자열 |
| `tags` | 최대 5개. 소문자로 바꾸고 양옆 공백을 지워 저장합니다. 빈 태그 불가, 태그당 최대 50자, 정규화 후 중복은 하나로 합칩니다 |
| `imageKeys` | 최대 10개. 본인이 발급받은 키여야 하며 저장소에 파일이 있어야 합니다. 순서가 글 안의 사진 순서입니다 |
| `thumbnailKey` | 선택. 주면 `imageKeys` 중 하나여야 합니다. 없으면 첫 사진, 사진도 없으면 `null` |

**응답 `201 Created`**

```json
{ "id": "0K3QYH1N6A8ZP" }
```

- 검증에 실패하거나 사진 키 중 하나라도 저장소에 없으면 `400`이고, 글과 사진 상태는 바뀌지 않습니다.

## PUT `/posts/{id}`

본문은 `POST /posts`와 같습니다. 글 전체를 새 내용으로 바꿉니다.

- 빠진 사진은 삭제 대상이 되고 정리 배치가 지웁니다.
- 작성자가 아니면 `403`, 글이 없거나 삭제됐으면 `404`입니다.

**응답 `200 OK`**: `{ "id": "0K3QYH1N6A8ZP" }`

## DELETE `/posts/{id}`

글을 소프트 삭제합니다. 데이터는 남고 삭제 시각이 기록됩니다. 글의 사진은 삭제 대상이 됩니다. 복구 API는 없습니다.

- 작성자가 아니면 `403`, 글이 없거나 이미 삭제됐으면 `404`입니다.

**응답 `204 No Content`**

## POST /posts/{id}/likes · DELETE /posts/{id}/likes

좋아요를 누르거나 취소합니다. 이미 누른 글에 다시 누르거나, 누르지 않은 글을 취소해도 오류 없이 현재 상태를 돌려줍니다.

**응답 `200 OK`**

```json
{ "liked": true, "likeCount": 39 }
```

- 글이 없거나 삭제됐으면 `404`입니다.
