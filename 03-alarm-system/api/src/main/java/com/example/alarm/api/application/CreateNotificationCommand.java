package com.example.alarm.api.application;

import java.util.Map;

public record CreateNotificationCommand(
		String idempotencyKey,
		long userId,
		String notificationTypeCode,
		Map<String, Object> variables
) {
}
