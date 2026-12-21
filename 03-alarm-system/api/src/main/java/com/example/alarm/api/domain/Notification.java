package com.example.alarm.api.domain;

import java.time.LocalDateTime;

public record Notification(
		long id,
		long userId,
		String title,
		String content,
		NotificationStatus status,
		LocalDateTime createdAt
) {

	public boolean hasSamePayload(NotificationContent notificationContent) {
		return userId == notificationContent.userId()
				&& title.equals(notificationContent.title())
				&& content.equals(notificationContent.content());
	}
}
