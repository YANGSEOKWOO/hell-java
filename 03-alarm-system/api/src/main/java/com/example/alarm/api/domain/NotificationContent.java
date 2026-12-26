package com.example.alarm.api.domain;

import java.util.Map;

public record NotificationContent(
		long userId,
		long notificationTypeId,
		Map<String, Object> variables
) {
}
