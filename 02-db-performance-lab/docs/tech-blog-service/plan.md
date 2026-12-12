# Plan: 기술 블로그 서비스

## 설계

- 계층은 기존 관례를 따릅니다: `controller` → `service` → `repository`(JdbcClient), DTO는 record, Lombok, `Clock` 빈 주입, `GlobalExceptionHandler`.
- 기존 `Record*` 코드와 테스트는 지우고 `Post*`로 교체합니다. 루트 `schema.sql`을 새 스키마로 바꿉니다.
- 테이블: `members(id, name UNIQUE)`, `posts(id TSID, member_id, title, content, thumbnail_key, like_count, view_count, created_at, updated_at, deleted_at)`, `post_tags(post_id, tag)`, `post_images(file_key, member_id, post_id NULL, status, created_at)`, `post_likes(post_id, member_id) PK`, `post_views(post_id, member_id, view_date) PK`.
- 인덱스: `posts(like_count, id)`, `posts(member_id, id)`, `post_tags(tag, post_id)`. 최신순은 PK(TSID) 역순을 씁니다.
- 회원 식별: `X-Member-Id` 헤더를 `@RequestHeader(required=false)`로 받고, 필요한 API에서 없으면 401.
- 사진: `ImageStorage` 인터페이스(`presign`, `exists`, `delete`)와 `InMemoryImageStorage`. 정리 배치는 `ImageCleanupService.cleanup()` 메서드.
- Cursor: `CursorCodec`이 JSON → Base64URL + HMAC-SHA256(JDK `javax.crypto`, 새 의존성 없음). Jackson은 webmvc에 포함돼 있습니다.
- 검색: `PostQueryService`가 경로를 고릅니다. 제목·내용은 `findRange(rangeStartId, size)` 서브쿼리 + LIKE를 N번까지 반복하고, 작성자·태그·첫 화면은 인덱스 쿼리 한 번입니다.
- 설정: `blog.page-size=12`, `blog.search.range-size=10000`, `blog.search.max-ranges=5`, `blog.cursor.secret`, `blog.cursor.ttl=30m`.
- 테스트: 서비스·코덱은 단위 테스트, SQL은 `lab-mysql`의 `blog_test` DB 통합 테스트(`@SpringBootTest` + `test` 프로필, 각 테스트 전 테이블 비우기).

## Phase 1: 기반

- [x] T1: `records` 코드·테스트 삭제, 새 `schema.sql`, `test` 프로필(`blog_test` DB, `spring.sql.init`)과 빈 통합 테스트 1개로 연결 확인 — verify: `./gradlew test`
- [x] T2: `CursorCodec` 서명·검증·만료 (AC-35 일부, AC-36, AC-36a, AC-37) — verify: `CursorCodecTest`
- CHECKPOINT

## Phase 2: 목록·검색 (마감 대비 먼저 진행, 테스트 데이터는 레포지토리로 직접 넣음)

- [x] T9: 첫 화면 최신순·좋아요순·기간, 12개·hasNext, 항목 필드, 삭제 글 제외 (AC-8 일부, AC-23, AC-24, AC-25, AC-38) — verify: `PostListIntegrationTest`
- [x] T10: 작성자·태그 검색, 파라미터 검증 (AC-26, AC-27, AC-32, AC-33, AC-34, AC-39) — verify: `PostSearchIntegrationTest`
- [x] T11: 제목·내용 구간 LIKE, 자동 구간 이동, N 상한, `needMoreSearch`·`searchedUntil`, 구간 안 좋아요순 (AC-28, AC-29, AC-30, AC-31) — verify: `PostRangeSearchIntegrationTest` (구간 크기 설정을 줄여 경계 검증)
- [x] T12: Cursor로 이어 받기(중복·누락 없음, 새 글 미포함), 변조·만료 시 reset (AC-35, AC-36, AC-36a, AC-37) — verify: `PostCursorIntegrationTest`
- CHECKPOINT

## Phase 3: 글·사진

- [x] T3: 글 작성 API, 헤더 인증, 태그 정규화·개수 검증, 썸네일 기본값 (AC-1, AC-2, AC-3, AC-4, AC-9, AC-40) — verify: `PostCommandIntegrationTest`
- [x] T4: 업로드 URL 발급, 사진 개수·형식·크기 검증, 파일 존재 확인, `ACTIVE` 전환 (AC-5, AC-10, AC-11, AC-12, AC-13, AC-41) — verify: `PostImageIntegrationTest`
- [x] T5: 글 수정·소프트 삭제, 권한, 사진 `DELETED` 전환 (AC-6, AC-7, AC-14, AC-15) — verify: `PostUpdateDeleteIntegrationTest`
- [x] T6: 정리 배치 (AC-16, AC-17) — verify: `ImageCleanupIntegrationTest`
- CHECKPOINT

## Phase 4: 상세·좋아요·조회수

- [x] T7: 상세 조회(삭제 글 404), 조회수 하루 1회(KST), 비회원 미집계 (AC-8 일부, AC-20, AC-21, AC-22) — verify: `PostViewIntegrationTest`
- [x] T8: 좋아요·취소, 중복 무시 (AC-18, AC-19, AC-42) — verify: `PostLikeIntegrationTest`
- CHECKPOINT

## Risks

1. TSID와 테스트의 시각 조작이 어긋날 수 있습니다 → 테스트 데이터는 지정한 시각으로 TSID를 만들어 넣습니다.
## 테스트 구성 (구현 후 정리)

- 입력 형식·길이 검증(AC-3, AC-5, AC-11, AC-33, AC-34, AC-39, AC-40, AC-41 썸네일)은 `ControllerValidationTest`(`@WebMvcTest`, DB 없음)가 봅니다.
- 권한, 사진 사용 가능 여부, KST 날짜, 좋아요 수 변경 분기는 서비스 단위 테스트(`service/*ServiceTest`)가 봅니다.
- SQL과 전체 흐름은 통합 테스트(`post/*IntegrationTest`, `ImageCleanupIntegrationTest`)가 봅니다.
