package com.example.alarm.api.application;

import java.time.LocalDateTime;

import com.example.alarm.api.domain.NotificationDeliveryRepository;
import com.example.alarm.api.domain.NotificationPublishException;
import com.example.alarm.api.domain.PublishStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 발송 작업 중 재시도 시각이 도래한 작업을 주기적으로 다시 발행합니다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RepublishScheduler {

	private static final int BATCH_SIZE = 100;
	private static final long INITIAL_RETRY_DELAY_SECONDS = 30;
	private static final long MAX_RETRY_DELAY_SECONDS = 300;

	private final NotificationDeliveryRepository notificationDeliveryRepository;
	private final NotificationPublisherResolver notificationPublisherResolver;

	@Value("${notification.publisher-type}")
	private String publisherType;

	// 서버가 여러 대여도 한 대만 실행
	@Scheduled(fixedDelay = 10_000)
	@SchedulerLock(name = "republish", lockAtMostFor = "10m")
	public void republish() {
		var now = LocalDateTime.now();
		var publisher = notificationPublisherResolver.resolve(publisherType);

		for (var delivery : notificationDeliveryRepository.findExpiredForRetry(now, BATCH_SIZE)) {
			int updated = notificationDeliveryRepository.markRetryExhausted(delivery.id(), PublishStatus.UNKNOWN);
			if (updated > 0) {
				log.warn("발송 재시도 기간 초과, 결과 불명 delivery_id={}", delivery.id());
			}
		}

		for (var delivery : notificationDeliveryRepository.findDueForRetry(now, BATCH_SIZE)) {
			try {
				publisher.publish(delivery.id());
			} catch (NotificationPublishException e) {
				log.warn("발송 작업 재발행 실패 delivery_id={}", delivery.id(), e);
				notificationDeliveryRepository.scheduleRetry(delivery.id(),
						LocalDateTime.now().plusSeconds(calculateRetryDelaySeconds(delivery.retryCount())));
				continue;
			}
			notificationDeliveryRepository.markPublished(delivery.id(), LocalDateTime.now());
		}
	}

	private long calculateRetryDelaySeconds(int retryCount) {
		long delaySeconds = INITIAL_RETRY_DELAY_SECONDS;
		for (int attempt = 0; attempt < retryCount && delaySeconds < MAX_RETRY_DELAY_SECONDS; attempt++) {
			if (delaySeconds > MAX_RETRY_DELAY_SECONDS / 2) {
				return MAX_RETRY_DELAY_SECONDS;
			}
			delaySeconds *= 2;
		}
		return delaySeconds;
	}
}
