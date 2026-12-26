package com.example.alarm.api.domain;

import java.time.LocalDateTime;
import java.util.Map;

public record Notification(
		long id,
		String idempotencyKey,
		LocalDateTime idempotencyExpiresAt,
		long userId,
		long notificationTypeId,
		Map<String, Object> variables,
		LocalDateTime createdAt
) {

	public boolean hasSamePayload(NotificationContent notificationContent) {
		return userId == notificationContent.userId()
				&& notificationTypeId == notificationContent.notificationTypeId()
				&& variables.equals(notificationContent.variables());
	}
}
