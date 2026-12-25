package com.example.alarm.worker;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;

/**
 * 서버가 시작되면 스레드 하나로 SQS 롱 폴링을 반복합니다.
 * 한 번 받은 메시지를 모두 처리(로그)하고 지운 뒤 다음 폴링을 합니다.
 */
@Slf4j
@Component
public class NotificationPoller implements SmartLifecycle {

	private static final int WAIT_TIME_SECONDS = 20;
	private static final int MAX_NUMBER_OF_MESSAGES = 10;
	private static final int VISIBILITY_TIMEOUT = 30;
	private static final long RETRY_DELAY_MILLIS = 1_000;

	private final SqsClient sqsClient;
	private final NotificationMessageHandler messageHandler;
	private final String queueUrl;

	private volatile boolean running;
	private Thread thread;

	public NotificationPoller(SqsClient sqsClient, NotificationMessageHandler messageHandler,
			@Value("${sqs.queue-url}") String queueUrl) {
		this.sqsClient = sqsClient;
		this.messageHandler = messageHandler;
		this.queueUrl = queueUrl;
	}

	@Override
	public void start() {
		if (queueUrl.isBlank()) {
			log.warn("SQS_QUEUE_URL 이 없어 SQS 폴링을 시작하지 않습니다");
			return;
		}
		ReceiveMessageRequest request = ReceiveMessageRequest.builder()
				.queueUrl(queueUrl)
				.waitTimeSeconds(WAIT_TIME_SECONDS)
				.maxNumberOfMessages(MAX_NUMBER_OF_MESSAGES)
				.visibilityTimeout(VISIBILITY_TIMEOUT)
				.build();
		log.info("SQS 폴링 시작 waitTimeSeconds={} maxNumberOfMessages={} visibilityTimeout={}",
				request.waitTimeSeconds(), request.maxNumberOfMessages(), request.visibilityTimeout());

		running = true;
		thread = new Thread(() -> poll(request), "sqs-poller");
		thread.start();
	}

	private void poll(ReceiveMessageRequest request) {
		while (running) {
			try {
				for (Message message : sqsClient.receiveMessage(request).messages()) {
					try {
						messageHandler.handle(message.body());
					} catch (IllegalArgumentException e) {
						log.warn("SQS 메시지 처리 실패 messageId={}", message.messageId(), e);
						continue;
					}
					sqsClient.deleteMessage(builder -> builder
							.queueUrl(queueUrl)
							.receiptHandle(message.receiptHandle()));
				}
			} catch (Exception e) {
				if (!running) {
					break;
				}
				log.error("SQS 폴링 실패, {}ms 뒤 다시 시도합니다", RETRY_DELAY_MILLIS, e);
				sleepBeforeRetry();
			}
		}
		log.info("SQS 폴링 종료");
	}

	private void sleepBeforeRetry() {
		try {
			Thread.sleep(RETRY_DELAY_MILLIS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	// 1초 대기는 바로 깨우지만, 진행 중인 롱 폴링은 최대 20초 뒤에 끝납니다.
	// 받은 메시지를 지우고 나서 종료하도록 폴링 스레드가 끝날 때까지 기다립니다.
	@Override
	public void stop() {
		running = false;
		if (thread == null) {
			return;
		}
		thread.interrupt();
		try {
			thread.join((WAIT_TIME_SECONDS + 5) * 1_000L);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	@Override
	public boolean isRunning() {
		return running;
	}
}
