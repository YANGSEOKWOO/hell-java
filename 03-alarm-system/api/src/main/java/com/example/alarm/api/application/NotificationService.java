package com.example.alarm.api.application;

import java.time.LocalDateTime;
import java.util.List;

import com.example.alarm.api.domain.Notification;
import com.example.alarm.api.domain.NotificationContent;
import com.example.alarm.api.domain.NotificationDelivery;
import com.example.alarm.api.domain.NotificationDeliveryRepository;
import com.example.alarm.api.domain.NotificationPublishException;
import com.example.alarm.api.domain.NotificationRepository;
import com.example.alarm.api.domain.NotificationStatus;
import com.example.alarm.api.domain.NotificationType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
	 * 등록 트랜잭션은 NotificationRegistrationService에 위임합니다.
	 * 이 서비스에는 트랜잭션을 적용하지 않아 DB 등록 커밋 이후 SQS 발행을 진행합니다.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

	private final NotificationRepository notificationRepository;
	private final NotificationDeliveryRepository notificationDeliveryRepository;
	private final NotificationRegistrationService notificationRegistrationService;
	private final NotificationPublisherResolver notificationPublisherResolver;

	@Value("${notification.publisher-type}")
	private String publisherType;

	public CreateResult create(String idempotencyKey, NotificationContent content) {
		var existing = notificationRepository.findByIdempotencyKey(idempotencyKey);
		if (existing.isPresent()) {
			return existingResult(existing.get(), content);
		}

		long id;
		try {
			id = notificationRegistrationService.register(idempotencyKey, content,
					List.of(NotificationType.EMAIL, NotificationType.KAKAO));
		} catch (DuplicateKeyException e) {
			// 같은 키로 동시에 들어온 다른 요청이 먼저 넣었습니다.
			var inserted = notificationRepository.findByIdempotencyKey(idempotencyKey).orElseThrow();
			return existingResult(inserted, content);
		}

		var publisher = notificationPublisherResolver.resolve(publisherType);
		for (var delivery : notificationDeliveryRepository.findByNotificationId(id)) {
			try {
				publisher.publish(delivery.id());
			} catch (NotificationPublishException e) {
				log.warn("발송 작업 발행 실패 delivery_id={}", delivery.id(), e);
				continue;
			}
			notificationDeliveryRepository.markPublished(delivery.id(), LocalDateTime.now());
		}
		var notification = notificationRepository.findById(id).orElseThrow();
		var deliveries = notificationDeliveryRepository.findByNotificationId(id);
		return new CreateResult(notification, deliveries, CreateResult.ResultType.NEW);
	}

	private CreateResult existingResult(Notification notification, NotificationContent content) {
		if (!notification.hasSamePayload(content)) {
			throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
					"같은 Idempotency-Key 로 다른 내용의 요청이 들어왔습니다");
		}

		var deliveries = notificationDeliveryRepository.findByNotificationId(notification.id());
		boolean completed = !deliveries.isEmpty() && deliveries.stream().allMatch(this::isFinalStatus);
		CreateResult.ResultType resultType = completed
				? CreateResult.ResultType.COMPLETED
				: CreateResult.ResultType.PROCESSING;
		return new CreateResult(notification, deliveries, resultType);
	}

	private boolean isFinalStatus(NotificationDelivery delivery) {
		return delivery.status() == NotificationStatus.DONE || delivery.status() == NotificationStatus.FAIL;
	}

	public Notification get(long id) {
		return notificationRepository.findById(id)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
	}

	public List<NotificationDelivery> getDeliveries(long notificationId) {
		return notificationDeliveryRepository.findByNotificationId(notificationId);
	}

	public record CreateResult(Notification notification, List<NotificationDelivery> deliveries,
			ResultType resultType) {

		public enum ResultType {
			NEW, PROCESSING, COMPLETED
		}
	}
}
