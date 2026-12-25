package com.example.alarm.api.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.example.alarm.api.application.NotificationService;
import com.example.alarm.api.application.NotificationService.CreateResult.ResultType;
import com.example.alarm.api.domain.NotificationContent;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import software.amazon.awssdk.services.sqs.SqsClient;

/**
 * 같은 Idempotency-Key 로 동시에 들어온 요청이 한 건만 등록되는지 확인합니다(spec.md 의 AC-4).
 * UNIQUE 제약으로 막기 때문에 compose 의 MySQL(127.0.0.1:3307)이 떠 있어야 합니다.
 * 키는 매번 새로 만들어 이전 실행의 데이터와 겹치지 않게 합니다.
 */
@SpringBootTest(properties = "sqs.queue-url=")
class NotificationConcurrencyTest {

	private static final int THREADS = 10;

	@Autowired
	private NotificationService notificationService;

	@Autowired
	private JdbcClient jdbcClient;

	// 큐 URL 을 비워 발행하지 않으므로 SQS 클라이언트는 목으로 둡니다(리전 설정 없이 뜨도록).
	@MockitoBean
	private SqsClient sqsClient;

	@Test
	void 같은_키로_동시에_요청하면_한_건만_등록된다() throws InterruptedException {
		var key = "race-" + UUID.randomUUID();
		var content = new NotificationContent(2L, "t", "c");

		var start = new CountDownLatch(1);
		var done = new CountDownLatch(THREADS);
		var created = new AtomicInteger();
		var existing = new AtomicInteger();
		var errors = new ConcurrentLinkedQueue<Throwable>();

		try (var executor = Executors.newFixedThreadPool(THREADS)) {
			for (int i = 0; i < THREADS; i++) {
				executor.submit(() -> {
					try {
						start.await();
						var result = notificationService.create(key, content);
						(result.resultType() == ResultType.NEW ? created : existing).incrementAndGet();
					} catch (Throwable e) {
						errors.add(e);
					} finally {
						done.countDown();
					}
				});
			}
			// 모든 스레드를 한 번에 출발시켜 조회와 INSERT 가 겹치게 합니다.
			start.countDown();
			assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
		}

		assertThat(errors).isEmpty();
		assertThat(created).hasValue(1);
		assertThat(existing).hasValue(THREADS - 1);
		assertThat(countByKey(key)).isEqualTo(1);
	}

	private long countByKey(String key) {
		return jdbcClient.sql("SELECT COUNT(*) FROM notification WHERE idempotency_key = ?")
				.param(key)
				.query(Long.class)
				.single();
	}
}
