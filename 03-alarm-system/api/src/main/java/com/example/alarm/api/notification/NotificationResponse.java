package com.example.alarm.api.notification;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;

public record NotificationResponse(
		@JsonProperty("notification_id") long notificationId,
		@JsonProperty("created_at") LocalDateTime createdAt,
		@JsonProperty("status") NotificationStatus status
) {

	static NotificationResponse from(Notification notification) {
		return new NotificationResponse(notification.id(), notification.createdAt(), notification.status());
	}
}
