CREATE TABLE IF NOT EXISTS records (
  id         BIGINT       NOT NULL,
  title      VARCHAR(100) NOT NULL,
  content    TEXT         NOT NULL,
  category   VARCHAR(50)  NOT NULL,
  created_at DATETIME(6)  NOT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 10-index-explain 실험에서 사용
CREATE INDEX idx_records_category ON records (category);
