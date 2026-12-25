package com.example.alarm.worker;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationMessageHandler {

	private final ObjectMapper objectMapper;

	public void handle(String messageBody) {
		JsonNode body;
		try {
			body = objectMapper.readTree(messageBody);
		} catch (JacksonException e) {
			throw new IllegalArgumentException("SQS 메시지 본문이 올바른 JSON 형식이 아닙니다", e);
		}

		JsonNode deliveryIdNode = body == null || !body.isObject() ? null : body.get("delivery_id");
		if (deliveryIdNode == null || !deliveryIdNode.isIntegralNumber() || !deliveryIdNode.canConvertToLong()) {
			throw new IllegalArgumentException("SQS 메시지에 유효한 delivery_id가 없습니다");
		}

		long deliveryId = deliveryIdNode.longValue();
		if (deliveryId <= 0) {
			throw new IllegalArgumentException("delivery_id는 양수여야 합니다");
		}
		log.info("알림 발송 작업 수신 delivery_id={}", deliveryId);
	}
}
