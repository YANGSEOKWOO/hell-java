package com.example.alarm.api.infra.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.services.sqs.SqsClient;

@Configuration
public class SqsConfig {

	// 리전은 AWS_REGION, 자격 증명은 기본 공급자(환경 변수의 임시 키)를 씁니다.
	@Bean(destroyMethod = "close")
	public SqsClient sqsClient() {
		return SqsClient.create();
	}
}