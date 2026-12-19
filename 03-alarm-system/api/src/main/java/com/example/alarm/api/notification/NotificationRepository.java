package com.example.alarm.api.notification;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class NotificationRepository {

	private static final String SELECT_COLUMNS = """
			SELECT id, idempotency_key, user_id, title, content, status, created_at, queued_at
			FROM notification
			""";

	private final JdbcClient jdbcClient;

	public Optional<Notification> findById(long id) {
		return jdbcClient.sql(SELECT_COLUMNS + "WHERE id = ?")
				.param(id)
				.query(this::mapRow)
				.optional();
	}

	public Optional<Notification> findByIdempotencyKey(String idempotencyKey) {
		return jdbcClient.sql(SELECT_COLUMNS + "WHERE idempotency_key = ?")
				.param(idempotencyKey)
				.query(this::mapRow)
				.optional();
	}

	// 같은 키가 이미 있으면 DuplicateKeyException 이 납니다.
	public long insert(String idempotencyKey, CreateNotificationRequest request) {
		KeyHolder keyHolder = new GeneratedKeyHolder();
		jdbcClient.sql("""
						INSERT INTO notification (idempotency_key, user_id, title, content, status)
						VALUES (?, ?, ?, ?, ?)
						""")
				.params(idempotencyKey, request.userId(), request.title(), request.content(),
						NotificationStatus.PENDING.name())
				.update(keyHolder);
		return keyHolder.getKey().longValue();
	}

	public void markQueued(long id) {
		jdbcClient.sql("UPDATE notification SET queued_at = NOW() WHERE id = ? AND queued_at IS NULL")
				.param(id)
				.update();
	}

	// 만든 지 30초가 지났는데 아직 SQS 에 넣지 못한 알림입니다.
	public List<Long> findUnqueuedIds() {
		return jdbcClient.sql("""
						SELECT id FROM notification
						WHERE queued_at IS NULL AND created_at <= NOW() - INTERVAL 30 SECOND
						ORDER BY id
						LIMIT 100
						""")
				.query(Long.class)
				.list();
	}

	private Notification mapRow(ResultSet rs, int rowNum) throws SQLException {
		return new Notification(
				rs.getLong("id"),
				rs.getString("idempotency_key"),
				rs.getLong("user_id"),
				rs.getString("title"),
				rs.getString("content"),
				NotificationStatus.valueOf(rs.getString("status")),
				rs.getObject("created_at", java.time.LocalDateTime.class),
				rs.getObject("queued_at", java.time.LocalDateTime.class)
		);
	}
}
