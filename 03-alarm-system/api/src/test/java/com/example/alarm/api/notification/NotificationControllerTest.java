package com.example.alarm.api.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import com.example.alarm.api.application.NotificationService;
import com.example.alarm.api.domain.Notification;
import com.example.alarm.api.presentation.NotificationController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 컨트롤러의 입력 검증만 확인합니다(spec.md 의 AC-5, AC-6).
 * 서비스는 목으로 두고, 검증에 걸린 요청은 서비스까지 오지 않는지 봅니다.
 */
@WebMvcTest(NotificationController.class)
class NotificationControllerTest {

	private static final String VALID_KEY = "key-1";

	@Autowired
	private MockMvcTester mvc;

	@MockitoBean
	private NotificationService notificationService;

	static Stream<Arguments> invalidRequests() {
		return Stream.of(
				Arguments.of("헤더 없음", null, body("1", "\"PAYMENT_COMPLETED\"", "{}")),
				Arguments.of("헤더 빈 값", "", body("1", "\"PAYMENT_COMPLETED\"", "{}")),
				Arguments.of("헤더 101자", "k".repeat(101), body("1", "\"PAYMENT_COMPLETED\"", "{}")),
				Arguments.of("userId 없음", VALID_KEY, body(null, "\"PAYMENT_COMPLETED\"", "{}")),
				Arguments.of("notificationType 없음", VALID_KEY, body("1", null, "{}")),
				Arguments.of("notificationType 공백만", VALID_KEY, body("1", "\"   \"", "{}")),
				Arguments.of("notificationType 101자", VALID_KEY, body("1", "\"" + "T".repeat(101) + "\"", "{}")),
				Arguments.of("variables 없음", VALID_KEY, body("1", "\"PAYMENT_COMPLETED\"", null)),
				Arguments.of("userId가 0", VALID_KEY, body("0", "\"PAYMENT_COMPLETED\"", "{}")),
				Arguments.of("userId가 음수", VALID_KEY, body("-1", "\"PAYMENT_COMPLETED\"", "{}"))
		);
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("invalidRequests")
	void 입력이_잘못되면_400을_돌려주고_서비스를_부르지_않는다(String caseName, String key, String body) {
		var request = createRequest(key, body);

		assertThat(mvc.perform(request)).hasStatus(HttpStatus.BAD_REQUEST);
		verifyNoInteractions(notificationService);
	}

	@Test
	void 헤더_100자와_유형_코드_100자는_통과한다() {
		given(notificationService.create(any())).willReturn(
				new NotificationService.CreateResult(
						new Notification(1L, "key", null, 1L, 1L, Map.of(), LocalDateTime.now()),
						List.of(),
						NotificationService.CreateResult.ResultType.NEW));

		var request = createRequest("k".repeat(100), body("1", "\"" + "T".repeat(100) + "\"", "{}"));

		assertThat(mvc.perform(request)).hasStatus(HttpStatus.ACCEPTED);
	}

	@Test
	void 조회_id가_숫자가_아니면_400을_돌려준다() {
		assertThat(mvc.get().uri("/notifications/abc")).hasStatus(HttpStatus.BAD_REQUEST);
		verifyNoInteractions(notificationService);
	}

	@Test
	void 조회_id가_0이면_400을_돌려준다() {
		assertThat(mvc.get().uri("/notifications/0")).hasStatus(HttpStatus.BAD_REQUEST);
		verifyNoInteractions(notificationService);
	}

	private static MockHttpServletRequestBuilder createRequest(String key, String body) {
		var builder = post("/notifications")
				.contentType(MediaType.APPLICATION_JSON)
				.content(body);
		if (key != null) {
			builder.header("Idempotency-Key", key);
		}
		return builder;
	}

	// null 인 필드는 JSON 에서 뺍니다. 값은 JSON 리터럴 그대로 받습니다.
	private static String body(String userId, String notificationType, String variables) {
		var fields = new StringBuilder();
		append(fields, "userId", userId);
		append(fields, "notificationType", notificationType);
		append(fields, "variables", variables);
		return "{" + fields + "}";
	}

	private static void append(StringBuilder fields, String name, String value) {
		if (value == null) {
			return;
		}
		if (!fields.isEmpty()) {
			fields.append(',');
		}
		fields.append('"').append(name).append("\":").append(value);
	}
}
