package com.example.alarm.api.domain;

/** 알림 유형입니다. 발송 채널은 NotificationChannel 이 나타냅니다. */
public record NotificationType(
		long id,
		String code,
		String description
) {
}
