package com.example.alarm.api.notification;

import java.time.LocalDateTime;

public record Notification(
		long id,
		long userId,
		String title,
		String content,
		NotificationStatus status,
		LocalDateTime createdAt
) {

	boolean hasSamePayload(CreateNotificationRequest request) {
		return userId == request.userId()
				&& title.equals(request.title())
				&& content.equals(request.content());
	}
}
