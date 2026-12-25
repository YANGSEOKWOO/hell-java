package com.example.alarm.api.domain;

import java.time.LocalDateTime;

public record NotificationDelivery(
		long id,
		long notificationId,
		NotificationType notificationType,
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
