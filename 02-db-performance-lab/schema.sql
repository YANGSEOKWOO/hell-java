-- 기술 블로그 서비스 스키마. 요구사항: docs/requirements.md, 설계: docs/design-notes.md
-- id는 TSID(시간 순서로 커지는 64비트 정수)라 PK 역순이 곧 최신순이다.

CREATE TABLE IF NOT EXISTS members (
  id   BIGINT      NOT NULL,
  name VARCHAR(50) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_members_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS posts (
  id            BIGINT       NOT NULL,
  member_id     BIGINT       NOT NULL,
  title         VARCHAR(200) NOT NULL,
  content       MEDIUMTEXT   NOT NULL,
  thumbnail_key VARCHAR(255) NULL,
  like_count    INT          NOT NULL DEFAULT 0,
  view_count    INT          NOT NULL DEFAULT 0,
  created_at    DATETIME(6)  NOT NULL,
  updated_at    DATETIME(6)  NOT NULL,
  deleted_at    DATETIME(6)  NULL,      -- 소프트 삭제: 값이 있으면 삭제된 글
  PRIMARY KEY (id),
  KEY idx_posts_like (like_count, id),   -- 첫 화면 좋아요순
  KEY idx_posts_member (member_id, id)   -- 작성자 검색 최신순
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS post_tags (
  post_id BIGINT      NOT NULL,
  tag     VARCHAR(50) NOT NULL,          -- 소문자, 양옆 공백 제거
  PRIMARY KEY (post_id, tag),
  KEY idx_post_tags_tag (tag, post_id)   -- 태그 검색 최신순
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS post_images (
  file_key   VARCHAR(255) NOT NULL,
  member_id  BIGINT       NOT NULL,
  post_id    BIGINT       NULL,          -- PENDING이면 NULL
  status     VARCHAR(10)  NOT NULL,      -- PENDING, ACTIVE, DELETED
  sort_order INT          NULL,          -- 글 안에서의 순서 (첫 사진 = 기본 썸네일)
  created_at DATETIME(6)  NOT NULL,
  PRIMARY KEY (file_key),
  KEY idx_post_images_post (post_id),
  KEY idx_post_images_status (status, created_at)  -- 정리 배치
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS post_likes (
  post_id   BIGINT NOT NULL,
  member_id BIGINT NOT NULL,
  PRIMARY KEY (post_id, member_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS post_views (
  post_id   BIGINT NOT NULL,
  member_id BIGINT NOT NULL,
  view_date DATE   NOT NULL,              -- KST 날짜
  PRIMARY KEY (post_id, member_id, view_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
