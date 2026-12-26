package com.example.alarm.api.infra.config;

import java.time.Duration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.services.sqs.SqsClient;

@Configuration
public class SqsConfig {

	// 등록 직후 발행이 Scheduler 의 첫 재발행(30초 뒤)과 겹치지 않도록 짧게 둡니다. SDK 내부 재시도까지 포함한 시간입니다.
	private static final Duration API_CALL_TIMEOUT = Duration.ofSeconds(5);

	// 리전은 AWS_REGION, 자격 증명은 기본 공급자(환경 변수의 임시 키)를 씁니다.
	@Bean(destroyMethod = "close")
	public SqsClient sqsClient() {
		return SqsClient.builder()
				.overrideConfiguration(config -> config.apiCallTimeout(API_CALL_TIMEOUT))
				.build();
	}
}