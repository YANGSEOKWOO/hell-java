package com.example.alarm.api.notification;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 길이 제한은 notification 테이블의 컬럼 길이와 같습니다.
public record CreateNotificationRequest(
		@JsonProperty("user_id") @NotNull Long userId,
		@JsonProperty("title") @NotBlank @Size(max = 255) String title,
		@JsonProperty("content") @NotBlank String content
) {
}
