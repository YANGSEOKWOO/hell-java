package com.example.alarm.api.infra;

import com.example.alarm.api.domain.NotificationPublisher;
import com.example.alarm.api.domain.NotificationRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sqs.SqsClient;

@Slf4j
@Component
public class SqsNotificationPublisher implements NotificationPublisher {

	private final SqsClient sqsClient;
	private final NotificationRepository notificationRepository;
	private final String queueUrl;

	public SqsNotificationPublisher(SqsClient sqsClient, NotificationRepository notificationRepository,
			@Value("${sqs.queue-url}") String queueUrl) {
		this.sqsClient = sqsClient;
		this.notificationRepository = notificationRepository;
		this.queueUrl = queueUrl;
	}

	/**
	 * SQS 에 넣고 성공하면 queued_at 을 기록합니다.
	 * 실패하면 queued_at 이 NULL 로 남아 재발행 스케줄러가 다시 보냅니다.
	 */
	@Override
	public boolean publish(long notificationId) {
		if (queueUrl.isBlank()) {
			log.warn("SQS_QUEUE_URL 이 없어 발행하지 않습니다 notification_id={}", notificationId);
			return false;
		}
		try {
			sqsClient.sendMessage(builder -> builder
					.queueUrl(queueUrl)
					.messageBody("{\"notification_id\":" + notificationId + "}"));
		} catch (SdkException e) {
			log.warn("SQS 발행 실패 notification_id={}", notificationId, e);
			return false;
		}
		notificationRepository.markQueued(notificationId);
		return true;
	}
}

