# Spec: 기술 블로그 서비스

## 요약

기존 `records` 도메인을 기술 블로그 `posts` 도메인으로 교체합니다. 글 작성·수정·소프트 삭제, 사진 첨부(저장소 인터페이스 + 가짜 구현), 좋아요, 조회수, 목록·검색 API(`GET /posts`)를 구현합니다. 근거 문서는 `docs/requirements.md`와 `docs/design-notes.md`입니다.

## 결정과 가정

- `records` 코드·테이블을 `posts`로 교체합니다. 사용자 결정입니다.
- 회원 식별은 `X-Member-Id` 헤더로 합니다. 헤더가 없으면 비회원입니다. 회원가입·로그인 API는 없고 회원은 테이블에 미리 넣습니다. 사용자 결정(이번 단계에서 인증은 범위 밖)입니다.
- 사진 저장소는 `ImageStorage` 인터페이스와 메모리 가짜 구현만 둡니다. 사용자 결정입니다.
- SQL 테스트는 로컬 `lab-mysql`의 `blog_test` DB에서 통합 테스트로 돌립니다. 사용자 결정입니다.
- 좋아요는 취소할 수 있습니다. 사용자 결정입니다.
- 제목·내용 검색은 요청 한 번에 한 구간(`blog.search.range-size`, 기본 1만 행)만 찾습니다. 다음 구간은 사용자가 "더 이전 글에서 찾기"를 눌러 요청합니다. 근거: 측정상 구간 하나가 제목 약 8ms, 제목+내용 약 26ms입니다. (2026-12-13 변경: 요청당 최대 5구간 자동 넘김에서 바꿨습니다)
- 한 페이지 크기는 12, 구간 크기는 1만 행입니다. 테스트에서는 설정값으로 줄여 경계를 검증합니다.
- `id`는 TSID로 만듭니다. 시간 순서대로 커지므로 행 개수 구간의 전제를 만족합니다.
- Cursor 서명 키는 설정값(`blog.cursor.secret`)입니다.
- 작성자 이름(`members.name`)은 unique입니다.
- 기간 필터의 "최근 N"은 요청 시각 기준이며 시작 시각을 포함합니다(`created_at >= 시작 시각`).

## 범위 밖

- 실제 인증(회원가입, 로그인, 비밀번호), 실제 S3 연동
- 프런트엔드(사진 비율 표시, 기본 이미지 대체는 클라이언트 몫)
- 운영자 기능, 삭제 글 복구
- 실험 데이터 적재 스크립트 수정
- 정리 배치의 스케줄 설정(배치 로직은 메서드로 구현하고 테스트에서 직접 호출)

## 인수 조건

### 글 작성·수정·삭제

- AC-1: When 회원이 제목, 내용, 태그, 사진 키로 글 작성을 요청하면, the 서비스 shall 글을 저장하고 201과 글 id를 돌려줍니다.
- AC-2: If `X-Member-Id` 헤더 없이 글 작성·수정·삭제·좋아요를 요청하면, then the 서비스 shall 401을 돌려줍니다.
- AC-3: When 태그가 5개면, the 서비스 shall 저장합니다. If 태그가 6개면, then the 서비스 shall 400을 돌려주고 아무것도 저장하지 않습니다.
- AC-4: When 태그 `" Java "`로 저장하면, the 서비스 shall `java`로 저장합니다.
- AC-5: When 사진이 10장이면, the 서비스 shall 저장합니다. If 11장이면, then the 서비스 shall 400을 돌려주고 아무것도 저장하지 않습니다.
- AC-6: If 작성자가 아닌 회원이 글 수정·삭제를 요청하면, then the 서비스 shall 403을 돌려줍니다.
- AC-7: When 작성자가 글을 삭제하면, the 서비스 shall 행을 지우지 않고 삭제 시각을 기록합니다.
- AC-8: While 글이 삭제된 상태이면, the 서비스 shall 상세 조회에 404를, 목록·검색에서는 그 글을 빼고 돌려줍니다.
- AC-9: When 작성자가 썸네일을 지정하지 않으면, the 서비스 shall 첫 번째 사진을 썸네일로 씁니다. 사진도 없으면 썸네일은 `null`입니다.

### 사진

- AC-10: When 회원이 JPG·PNG·GIF·WEBP 형식과 15MB 이하 크기로 업로드 URL을 요청하면, the 서비스 shall 업로드 URL과 파일 키를 돌려주고 사진을 `PENDING`으로 기록합니다.
- AC-11: If 형식이 그 외이거나 크기가 15MB를 넘으면, then the 서비스 shall 400을 돌려줍니다. 정확히 15MB는 허용합니다.
- AC-12: If 글 저장 요청의 파일 키 중 하나라도 저장소에 없으면, then the 서비스 shall 400을 돌려주고 글과 사진 상태를 모두 바꾸지 않습니다.
- AC-13: When 글이 저장되면, the 서비스 shall 그 글의 사진을 `ACTIVE`로 바꿉니다.
- AC-14: When 글 수정에서 사진이 빠지면, the 서비스 shall 빠진 사진을 `DELETED`로 바꿉니다.
- AC-15: When 글이 삭제되면, the 서비스 shall 그 글의 사진을 모두 `DELETED`로 바꿉니다.
- AC-16: When 정리 배치가 실행되면, the 서비스 shall 24시간 지난 `PENDING`과 모든 `DELETED` 사진을 저장소에서 지우고 행을 지웁니다. 24시간이 안 된 `PENDING`은 남깁니다.
- AC-17: If 정리 배치에서 저장소 삭제가 실패하면, then the 서비스 shall 그 행을 남기고 나머지 사진은 계속 처리합니다.

### 좋아요·조회수

- AC-18: When 회원이 좋아요를 누르면, the 서비스 shall 좋아요 수를 1 올립니다. If 이미 누른 글에 다시 누르면, then 좋아요 수는 그대로입니다.
- AC-19: When 회원이 좋아요를 취소하면, the 서비스 shall 좋아요 수를 1 내립니다. If 누르지 않은 글을 취소하면, then 좋아요 수는 그대로입니다.
- AC-20: When 회원이 글 상세를 처음 조회하면, the 서비스 shall 조회수를 1 올립니다.
- AC-21: When 같은 회원이 같은 KST 날짜에 다시 조회하면, the 서비스 shall 조회수를 올리지 않습니다. When KST 날짜가 바뀐 뒤(00:00 KST 이후) 조회하면, the 서비스 shall 다시 1 올립니다.
- AC-22: When 비회원이 글 상세를 조회하면, the 서비스 shall 글을 돌려주고 조회수를 올리지 않습니다.

### 목록·검색 (`GET /posts`)

- AC-23: When 파라미터 없이 요청하면, the 서비스 shall 최신순으로 12개를 돌려줍니다. 글이 13개 이상이면 `hasNext=true`와 `nextCursor`를, 12개 이하이면 `hasNext=false`와 `nextCursor=null`을 줍니다.
- AC-24: When `sort=LIKES`로 요청하면, the 서비스 shall 좋아요 수 내림차순, 같으면 id 내림차순으로 돌려줍니다.
- AC-25: When `period=HOUR|WEEK|YEAR`로 요청하면, the 서비스 shall 요청 시각에서 1시간·7일·365일 전 이후에 작성된 글만 돌려줍니다. 시작 시각과 같은 글은 포함합니다.
- AC-26: When `searchType=AUTHOR`로 요청하면, the 서비스 shall 이름이 정확히 같은 작성자의 글만 돌려줍니다. 이름 일부만 같으면 돌려주지 않습니다.
- AC-27: When `searchType=TAG`로 요청하면, the 서비스 shall 검색어를 소문자로 바꾸고 양옆 공백을 지운 뒤 정확히 같은 태그가 붙은 글만 돌려줍니다.
- AC-28: When `searchType=TITLE|CONTENT|TITLE_CONTENT`로 요청하면, the 서비스 shall 해당 필드에 검색어가 일부라도 들어 있는 글만 최신 구간부터 돌려줍니다.
- AC-29: While 제목·내용 검색에서 한 구간의 일치 글이 12개를 넘으면, the 서비스 shall 12개를 주고 `needMoreSearch=false`로 같은 구간의 나머지를 다음 페이지(스크롤)로 이어 줍니다. (2026-12-13 변경: 요청 한 번에 한 구간만 찾습니다. 다음 구간으로 자동으로 넘어가지 않습니다)
- AC-30: When 제목·내용 검색에서 한 구간의 일치 글을 모두 보여 줬고 더 이전 글이 남아 있으면, the 서비스 shall 찾은 만큼 돌려주고 `needMoreSearch=true`, `searchedUntil`(그 구간의 가장 오래된 행의 작성 시각), `nextCursor`를 줍니다. 그 `nextCursor`로 요청하면 다음 구간 하나를 찾습니다. 남은 글이 없거나 다음 구간이 기간 밖이면 `hasNext=false`입니다.
- AC-31: When 제목·내용 검색에서 `sort=LIKES`로 요청하면, the 서비스 shall 구간 안의 일치 글을 좋아요순으로 돌려줍니다.
- AC-32: While 작성자·태그 검색이거나 검색이 없으면, the 서비스 shall `needMoreSearch=false`, `searchedUntil=null`을 줍니다.
- AC-33: If `searchType`과 `keyword` 중 하나만 오면, then the 서비스 shall 400을 돌려줍니다.
- AC-34: If `cursor`와 다른 파라미터가 함께 오면, then the 서비스 shall 400을 돌려줍니다.
- AC-35: When 유효한 `nextCursor`로 요청하면, the 서비스 shall 첫 요청과 같은 조건으로 이어지는 다음 12개를 중복·누락 없이 돌려줍니다. 첫 요청 뒤에 새 글이 들어와도 결과에 섞지 않습니다.
- AC-36: If Cursor의 서명이 맞지 않으면(변조), then the 서비스 shall 조건을 믿을 수 없으므로 첫 화면(최신순, 전체 기간) 첫 페이지를 돌려주고 `reset=true`를 줍니다.
- AC-36a: If Cursor의 서명은 맞지만 만료 시각(발급 후 30분)이 지났으면, then the 서비스 shall Cursor 안의 조건으로 첫 페이지를 다시 돌려주고 `reset=true`를 줍니다. 30분이 지나지 않았으면 정상으로 이어 받습니다.
- AC-37: When 페이지를 돌려줄 때마다, the 서비스 shall 새 `nextCursor`의 만료 시각을 그 시점부터 30분으로 다시 계산합니다.
- AC-38: When 목록 항목을 돌려줄 때, the 서비스 shall 작성자 이름, 제목, 썸네일 URL, 좋아요 수, 조회수, 작성 시각을 담습니다.

### API 명세 작성 때 추가 (사용자 승인)

- AC-39: If `TITLE`·`CONTENT`·`TITLE_CONTENT` 검색어가 양옆 공백을 지운 뒤 1자이면, then the 서비스 shall 400을 돌려줍니다. 2자는 허용합니다. `AUTHOR`·`TAG`는 1자도 허용합니다.
- AC-40: When 태그가 정규화 뒤 중복되면(`Java`, `java`), the 서비스 shall 하나로 합쳐 저장합니다. If 빈 태그이거나 51자 이상이면, then 400을 돌려줍니다. 50자는 허용합니다.
- AC-41: If 사진 키가 요청한 회원이 발급받은 키가 아니거나, `thumbnailKey`가 `imageKeys`에 없으면, then the 서비스 shall 400을 돌려주고 아무것도 바꾸지 않습니다.
- AC-42: When 좋아요·취소 요청을 처리하면, the 서비스 shall `{ liked, likeCount }`를 돌려줍니다.
- 마이페이지 내 글 목록은 별도 API 없이 `searchType=AUTHOR&keyword=<내 이름>`으로 조회합니다 (AC-26으로 검증).
