package com.example.alarm.api.application;

import com.example.alarm.api.domain.NotificationPublisher;
import com.example.alarm.api.domain.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * DB 에는 저장했지만 외부 브로커에 넣지 못한 알림을 10초마다 다시 보냅니다.
 * 막 만든 알림은 정상 발행 중일 수 있어 30초가 지난 것만 고릅니다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RepublishScheduler {

	private final NotificationRepository notificationRepository;
	private final NotificationPublisher notificationPublisher;

	@Scheduled(fixedDelay = 10_000)
	public void republish() {
		for (long id : notificationRepository.findUnqueuedIds()) {
			log.info("재발행 notification_id={}", id);
			notificationPublisher.publish(id);
		}
	}
}
