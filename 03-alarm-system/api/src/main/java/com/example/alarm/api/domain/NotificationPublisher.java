package com.example.alarm.api.domain;

/** 알림 발행 방식에 대한 애플리케이션 공통 인터페이스입니다. */
public interface NotificationPublisher {

	String getType();

	// 구현체는 5초 안에 성공하거나 예외를 던져야 합니다.
	// 이보다 길어지면 Scheduler 재발행과 겹치거나 Lock 이 먼저 풀릴 수 있습니다.
	void publish(long deliveryId) throws NotificationPublishException;
}
