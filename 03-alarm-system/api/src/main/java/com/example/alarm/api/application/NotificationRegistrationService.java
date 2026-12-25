package com.example.alarm.api.application;

import java.util.List;

import com.example.alarm.api.domain.NotificationContent;
import com.example.alarm.api.domain.NotificationDeliveryRepository;
import com.example.alarm.api.domain.NotificationRepository;
import com.example.alarm.api.domain.NotificationType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationRegistrationService {

	private final NotificationRepository notificationRepository;
	private final NotificationDeliveryRepository notificationDeliveryRepository;

	@Transactional
	public long register(String idempotencyKey, NotificationContent content,
			List<NotificationType> notificationTypes) {
		long notificationId = notificationRepository.insert(idempotencyKey, content);
		for (NotificationType notificationType : notificationTypes) {
			notificationDeliveryRepository.insert(notificationId, notificationType);
		}
		return notificationId;
	}
}
