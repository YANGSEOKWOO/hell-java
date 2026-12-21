package com.example.alarm.api.presentation;

import com.example.alarm.api.domain.Notification;
import com.example.alarm.api.domain.NotificationStatus;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;


public record NotificationResponse(
		@JsonProperty("notification_id") @Positive long notificationId,
		@JsonProperty("created_at") @NotNull LocalDateTime createdAt,
		@JsonProperty("status") @NotNull NotificationStatus status
) {

	static NotificationResponse from(Notification notification) {
		return new NotificationResponse(notification.id(), notification.createdAt(), notification.status());
	}
}
