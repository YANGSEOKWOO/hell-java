package com.example.alarm.api.application;

import com.example.alarm.api.domain.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class IdempotencyCleanupScheduler {

	private final NotificationRepository notificationRepository;

	@Scheduled(fixedDelay = 3_600_000)
	public void cleanupExpiredIdempotencyKeys() {
		int removedCount = notificationRepository.removeExpiredIdempotencyKeys();
		if (removedCount > 0) {
			log.info("만료된 멱등성 키 정리 완료 count={}", removedCount);
		}
	}
}
