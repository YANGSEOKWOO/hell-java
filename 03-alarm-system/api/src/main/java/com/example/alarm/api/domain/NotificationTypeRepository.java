package com.example.alarm.api.domain;

import java.util.Optional;

/** 알림 유형 저장소입니다. 구현은 infra 에 있습니다. */
public interface NotificationTypeRepository {

	Optional<NotificationType> findByCode(String code);

	Optional<NotificationType> findById(long id);
}
