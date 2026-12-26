package com.example.alarm.api.presentation;

import com.example.alarm.api.domain.Notification;
import com.example.alarm.api.domain.NotificationDelivery;
import com.example.alarm.api.domain.NotificationStatus;
import com.example.alarm.api.domain.NotificationChannel;
import com.example.alarm.api.domain.PublishStatus;
import java.time.LocalDateTime;
import java.util.List;

public record NotificationResponse(
		long notificationId,
		LocalDateTime createdAt,
		List<DeliveryResponse> deliveries
) {

	static NotificationResponse from(Notification notification, List<NotificationDelivery> deliveries) {
		return new NotificationResponse(notification.id(), notification.createdAt(), deliveries.stream()
				.map(DeliveryResponse::from)
				.toList());
	}

	public record DeliveryResponse(
			long deliveryId,
			NotificationChannel notificationChannel,
			PublishStatus publishStatus,
			NotificationStatus status
	) {

		private static DeliveryResponse from(NotificationDelivery delivery) {
			return new DeliveryResponse(delivery.id(), delivery.notificationChannel(), delivery.publishStatus(),
					delivery.status());
		}
	}
}
