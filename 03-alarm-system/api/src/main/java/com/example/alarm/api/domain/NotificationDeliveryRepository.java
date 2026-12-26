package com.example.alarm.api.domain;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** 채널별 알림 발송 작업 저장소입니다. 구현은 infra 에 있습니다. */
public interface NotificationDeliveryRepository {

	Optional<NotificationDelivery> findById(long id);

	List<NotificationDelivery> findByNotificationId(long notificationId);

	long insert(long notificationId, NotificationChannel notificationChannel);

	int markPublished(long id, LocalDateTime publishedAt);

	int scheduleRetry(long id, LocalDateTime nextRetryAt);

	List<NotificationDelivery> findDueForRetry(LocalDateTime now, int limit);

	List<NotificationDelivery> findExpiredForRetry(LocalDateTime now, int limit);

	int markRetryExhausted(long id, PublishStatus finalStatus);
}
