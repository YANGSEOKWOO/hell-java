package com.example.alarm.api.presentation;

import com.example.alarm.api.application.NotificationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/notifications")
@RequiredArgsConstructor
public class NotificationController {

	private final NotificationService notificationService;

	// 새로 등록하면 201, 같은 키·같은 내용이면 200(기존 알림), 같은 키·다른 내용이면 422 입니다.
	@PostMapping
	public ResponseEntity<NotificationResponse> create(
			@RequestHeader("Idempotency-Key") @NotBlank @Size(max = 100) String idempotencyKey,
			@Valid @RequestBody CreateNotificationRequest request) {
		var result = notificationService.create(idempotencyKey, request.toNotificationContent());
		var status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
		return ResponseEntity.status(status).body(NotificationResponse.from(result.notification()));
	}

	@GetMapping("/{notificationId}")
	public NotificationResponse get(@PathVariable @Positive long notificationId) {
		return NotificationResponse.from(notificationService.get(notificationId));
	}
}
