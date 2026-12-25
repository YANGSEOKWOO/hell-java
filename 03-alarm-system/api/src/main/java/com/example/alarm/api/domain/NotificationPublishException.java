package com.example.alarm.api.domain;

public class NotificationPublishException extends Exception {

	private static final long serialVersionUID = 1L;

	public NotificationPublishException(String message) {
		super(message);
	}

	public NotificationPublishException(String message, Throwable cause) {
		super(message, cause);
	}
}
