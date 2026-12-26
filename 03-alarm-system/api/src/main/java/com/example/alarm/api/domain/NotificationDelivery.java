package com.example.alarm.api.domain;

import java.time.LocalDateTime;

public record NotificationDelivery(
		long id,
		long notificationId,
		NotificationChannel notificationChannel,
		PublishStatus publishStatus,
		NotificationStatus status,
		LocalDateTime createdAt,
		LocalDateTime publishedAt,
		LocalDateTime startedAt,
		LocalDateTime completedAt,
		int retryCount,
		LocalDateTime nextRetryAt
) {
}
