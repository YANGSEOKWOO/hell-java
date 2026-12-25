package com.example.alarm.api.domain;

/** 알림 발행 방식에 대한 애플리케이션 공통 인터페이스입니다. */
public interface NotificationPublisher {

	String getType();

	void publish(long deliveryId) throws NotificationPublishException;
}
