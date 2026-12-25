package com.example.alarm.api.infra;

import com.example.alarm.api.domain.NotificationPublisher;
import com.example.alarm.api.domain.NotificationPublishException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sqs.SqsClient;

@Slf4j
@Component
public class SqsNotificationPublisher implements NotificationPublisher {

	private final SqsClient sqsClient;
	private final String queueUrl;

	public SqsNotificationPublisher(SqsClient sqsClient, @Value("${sqs.queue-url}") String queueUrl) {
		this.sqsClient = sqsClient;
		this.queueUrl = queueUrl;
	}

	@Override
	public String getType() {
		return "SQS";
	}

	/**
	 * SQS에 발송 작업 ID를 전달합니다. 상태 변경은 호출자가 담당합니다.
	 */
	@Override
	public void publish(long deliveryId) throws NotificationPublishException {
		if (queueUrl.isBlank()) {
			String message = "SQS_QUEUE_URL 이 없어 발행하지 않습니다 delivery_id=" + deliveryId;
			log.warn(message);
			throw new NotificationPublishException(message);
		}
		try {
			sqsClient.sendMessage(builder -> builder
					.queueUrl(queueUrl)
					.messageBody("{\"delivery_id\":" + deliveryId + "}"));
		} catch (SdkException e) {
			log.warn("SQS 발행 실패 delivery_id={}", deliveryId, e);
			throw new NotificationPublishException("SQS 발행 실패 delivery_id=" + deliveryId, e);
		}
	}
}

