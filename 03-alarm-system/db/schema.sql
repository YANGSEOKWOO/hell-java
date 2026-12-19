CREATE TABLE notification (
    id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    idempotency_key VARCHAR(100) COLLATE utf8mb4_0900_bin NOT NULL,
    user_id         BIGINT       NOT NULL,
    title           VARCHAR(255) NOT NULL,
    content         TEXT         NOT NULL,
    status          VARCHAR(20)  NOT NULL,
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    queued_at       DATETIME     NULL,
    started_at      DATETIME     NULL,
    completed_at    DATETIME     NULL,
    UNIQUE KEY uk_notification_idempotency_key (idempotency_key)
);
