package com.example.alarm.api.domain;

public record NotificationContent(
		long userId,
		String title,
		String content
) {
}
