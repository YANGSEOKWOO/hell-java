package com.example.alarm.api.notification;

// 1차에서는 PENDING 만 씁니다. 나머지는 2차에서 worker 가 씁니다.
public enum NotificationStatus {
	PENDING, SENDING, DONE, FAIL, UNKNOWN
}
