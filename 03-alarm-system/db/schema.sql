CREATE TABLE notification (
    id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    idempotency_key VARCHAR(100) COLLATE utf8mb4_0900_bin NULL,
    idempotency_expires_at DATETIME NULL,
    user_id         BIGINT       NOT NULL,
    title           VARCHAR(255) NOT NULL,
    content         TEXT         NOT NULL,
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_notification_idempotency_key (idempotency_key)
);

CREATE TABLE notification_delivery (
    id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    notification_id BIGINT       NOT NULL,
    notification_type ENUM('EMAIL', 'SMS', 'KAKAO', 'PUSH') NOT NULL,
    publish_status  VARCHAR(20)  NOT NULL,
    status          VARCHAR(20)  NOT NULL,
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at    DATETIME     NULL,
    started_at      DATETIME     NULL,
    completed_at    DATETIME     NULL,
    retry_count     INT          NOT NULL DEFAULT 0,
    next_retry_at   DATETIME     NULL,
    CONSTRAINT fk_notification_delivery_notification
        FOREIGN KEY (notification_id) REFERENCES notification (id),
    UNIQUE KEY uk_notification_delivery_notification_type (notification_id, notification_type)
);
