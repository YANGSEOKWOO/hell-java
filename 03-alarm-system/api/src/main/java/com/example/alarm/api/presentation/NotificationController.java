package com.example.alarm.api.presentation;

import com.example.alarm.api.application.CreateNotificationCommand;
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

	// 신규·처리 중 요청은 202, 이미 처리 완료된 중복 요청은 409 입니다.
	@PostMapping
	public ResponseEntity<NotificationResponse> create(
			@RequestHeader("Idempotency-Key") @NotBlank @Size(max = 100) String idempotencyKey,
			@Valid @RequestBody CreateNotificationRequest request) {
		var command = new CreateNotificationCommand(idempotencyKey, request.userId(),
				request.notificationType(), request.variables());
		var result = notificationService.create(command);
		var status = switch (result.resultType()) {
			case NEW, PROCESSING -> HttpStatus.ACCEPTED;
			case COMPLETED -> HttpStatus.CONFLICT;
		};
		var notification = result.notification();
		return ResponseEntity.status(status).body(NotificationResponse.from(notification, result.deliveries()));
	}

	@GetMapping("/{notificationId}")
	public NotificationResponse get(@PathVariable @Positive long notificationId) {
		var notification = notificationService.get(notificationId);
		var deliveries = notificationService.getDeliveries(notificationId);
		return NotificationResponse.from(notification, deliveries);
	}
}
