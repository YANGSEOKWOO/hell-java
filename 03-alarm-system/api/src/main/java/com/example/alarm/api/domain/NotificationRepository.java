package com.example.alarm.api.domain;

import java.time.LocalDateTime;
import java.util.Optional;

/** 알림 저장소입니다. 구현은 infra 에 있습니다. */
public interface NotificationRepository {

	Optional<Notification> findById(long id);

	Optional<Notification> findByIdempotencyKey(String idempotencyKey);

	// 같은 키가 이미 있으면 DuplicateKeyException 이 납니다.
	long insert(String idempotencyKey, NotificationContent content);

	void setIdempotencyExpiresAt(long notificationId, LocalDateTime expiresAt);

	int removeExpiredIdempotencyKeys();
}
