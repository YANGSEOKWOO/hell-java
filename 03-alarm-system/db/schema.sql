CREATE TABLE notification_type (
    id          BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    code        VARCHAR(100) NOT NULL,
    description VARCHAR(255) NULL,
    UNIQUE KEY uk_notification_type_code (code)
);

CREATE TABLE notification (
    id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    idempotency_key VARCHAR(100) COLLATE utf8mb4_0900_bin NULL,
    idempotency_expires_at DATETIME NULL,
    user_id         BIGINT       NOT NULL,
    notification_type_id BIGINT  NOT NULL,
    variables       JSON         NOT NULL,
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_notification_notification_type
        FOREIGN KEY (notification_type_id) REFERENCES notification_type (id),
    UNIQUE KEY uk_notification_idempotency_key (idempotency_key)
);

CREATE TABLE notification_delivery (
    id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    notification_id BIGINT       NOT NULL,
    notification_channel ENUM('EMAIL', 'SLACK') NOT NULL,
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
    UNIQUE KEY uk_notification_delivery_notification_channel
        (notification_id, notification_channel)
);

CREATE TABLE notification_template (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    notification_type_id BIGINT NOT NULL,
    notification_channel ENUM('EMAIL', 'SLACK') NOT NULL,
    title VARCHAR(255),
    content TEXT NOT NULL,

    CONSTRAINT fk_notification_template_notification_type
        FOREIGN KEY (notification_type_id)
        REFERENCES notification_type (id),

    UNIQUE KEY uk_notification_template_type_channel (notification_type_id, notification_channel)
);
