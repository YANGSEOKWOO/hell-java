package com.example.alarm.api.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * 트랜잭션을 걸지 않고 SQL 마다 바로 커밋합니다.
 * INSERT 가 SQS 발행 전에 커밋되어야 하고, UNIQUE 위반 뒤 재조회가 다른 요청이 넣은 행을 봐야 하기 때문입니다.
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

	private final NotificationRepository notificationRepository;
	private final NotificationPublisher notificationPublisher;

	public CreateResult create(String idempotencyKey, CreateNotificationRequest request) {
		var existing = notificationRepository.findByIdempotencyKey(idempotencyKey);
		if (existing.isPresent()) {
			return CreateResult.existing(existing.get(), request);
		}

		long id;
		try {
			id = notificationRepository.insert(idempotencyKey, request);
		} catch (DuplicateKeyException e) {
			// 같은 키로 동시에 들어온 다른 요청이 먼저 넣었습니다.
			var inserted = notificationRepository.findByIdempotencyKey(idempotencyKey).orElseThrow();
			return CreateResult.existing(inserted, request);
		}

		notificationPublisher.publish(id);
		return new CreateResult(notificationRepository.findById(id).orElseThrow(), true);
	}

	public Notification get(long id) {
		return notificationRepository.findById(id)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
	}

	public record CreateResult(Notification notification, boolean created) {

		static CreateResult existing(Notification notification, CreateNotificationRequest request) {
			if (!notification.hasSamePayload(request)) {
				throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
						"같은 Idempotency-Key 로 다른 내용의 요청이 들어왔습니다");
			}
			return new CreateResult(notification, false);
		}
	}
}
