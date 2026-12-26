package com.example.alarm.api.presentation;

import java.util.Map;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

// notificationType 은 알림 유형 코드이고, 길이 제한은 notification_type.code 컬럼 길이와 같습니다.
// 변수가 필요 없는 알림은 variables 를 빈 객체({})로 보냅니다.
public record CreateNotificationRequest(
		@NotNull @Positive Long userId,
		@NotBlank @Size(max = 100) String notificationType,
		@NotNull Map<String, Object> variables
) {
}
