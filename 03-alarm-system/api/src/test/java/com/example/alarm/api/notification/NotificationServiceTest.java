package com.example.alarm.api.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.LocalDateTime;
import java.util.Optional;

import com.example.alarm.api.application.NotificationPublisherResolver;
import com.example.alarm.api.application.NotificationRegistrationService;
import com.example.alarm.api.application.NotificationService;
import com.example.alarm.api.domain.Notification;
import com.example.alarm.api.domain.NotificationDeliveryRepository;
import com.example.alarm.api.domain.NotificationRepository;
import com.example.alarm.api.domain.NotificationContent;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * 동시 요청에서 INSERT 가 UNIQUE 위반으로 실패한 뒤의 분기를 확인합니다.
 * 실제 경쟁 테스트(NotificationConcurrencyTest)는 이 분기를 탄다는 보장이 없어 순서를 목으로 고정합니다.
 */
class NotificationServiceTest {

	private static final String KEY = "race-1";

	private final NotificationRepository repository = mock(NotificationRepository.class);
	private final NotificationDeliveryRepository deliveryRepository = mock(NotificationDeliveryRepository.class);
	private final NotificationRegistrationService registrationService = mock(NotificationRegistrationService.class);
	private final NotificationPublisherResolver publisherResolver = mock(NotificationPublisherResolver.class);
	private final NotificationService service = new NotificationService(repository, deliveryRepository,
			registrationService, publisherResolver);

	private final Notification inserted =
			new Notification(1L, KEY, null, 2L, "t", "c", LocalDateTime.now());

	@Test
	void 다른_요청이_먼저_넣었고_내용이_같으면_기존_알림을_돌려준다() {
		var content = new NotificationContent(2L, "t", "c");
		givenOtherRequestInsertedFirst(content);

		var result = service.create(KEY, content);

		assertThat(result.resultType()).isEqualTo(NotificationService.CreateResult.ResultType.PROCESSING);
		assertThat(result.notification()).isEqualTo(inserted);
		verify(publisherResolver, never()).resolve(anyString());
	}

	@Test
	void 다른_요청이_먼저_넣었고_내용이_다르면_422를_던진다() {
		var content = new NotificationContent(2L, "다른 제목", "c");
		givenOtherRequestInsertedFirst(content);

		assertThatThrownBy(() -> service.create(KEY, content))
				.isInstanceOfSatisfying(ResponseStatusException.class,
						e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT));
		verify(publisherResolver, never()).resolve(anyString());
	}

	// 처음 조회할 때는 없고, INSERT 는 UNIQUE 위반, 다시 조회하면 다른 요청이 넣은 행이 보입니다.
	private void givenOtherRequestInsertedFirst(NotificationContent content) {
		given(repository.findByIdempotencyKey(KEY)).willReturn(Optional.empty()).willReturn(Optional.of(inserted));
		given(registrationService.register(eq(KEY), eq(content), anyList()))
				.willThrow(new DuplicateKeyException("uk_notification_idempotency_key"));
	}
}
