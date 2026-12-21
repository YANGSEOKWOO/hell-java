package com.example.alarm.api.presentation;

import com.example.alarm.api.domain.NotificationContent;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

// 길이 제한은 notification 테이블의 컬럼 길이와 같습니다.
public record CreateNotificationRequest(
		@JsonProperty("user_id") @NotNull @Positive Long userId,
		@JsonProperty("title") @NotBlank @Size(max = 255) String title,
		@JsonProperty("content") @NotBlank String content
) {

	// 앞뒤 공백을 지운 값으로 저장하고, 같은 키로 다시 온 요청과도 이 값으로 비교합니다.
	public CreateNotificationRequest {
		title = title == null ? null : title.strip();
		content = content == null ? null : content.strip();
	}

	public NotificationContent toNotificationContent() {
		return new NotificationContent(userId, title, content);
	}
}
