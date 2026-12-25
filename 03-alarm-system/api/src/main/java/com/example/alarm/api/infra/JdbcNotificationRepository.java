package com.example.alarm.api.infra;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Optional;

import com.example.alarm.api.domain.Notification;
import com.example.alarm.api.domain.NotificationContent;
import com.example.alarm.api.domain.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JdbcNotificationRepository implements NotificationRepository {

	private static final String SELECT_COLUMNS = """
			SELECT id, idempotency_key, idempotency_expires_at,
					user_id, title, content, created_at
			FROM notification
			""";

	private final JdbcClient jdbcClient;

	@Override
	public Optional<Notification> findById(long id) {
		return jdbcClient.sql(SELECT_COLUMNS + "WHERE id = ?")
				.param(id)
				.query(this::mapRow)
				.optional();
	}

	@Override
	public Optional<Notification> findByIdempotencyKey(String idempotencyKey) {
		return jdbcClient.sql(SELECT_COLUMNS + "WHERE idempotency_key = ?")
				.param(idempotencyKey)
				.query(this::mapRow)
				.optional();
	}

	@Override
	public long insert(String idempotencyKey, NotificationContent content) {
		KeyHolder keyHolder = new GeneratedKeyHolder();
		jdbcClient.sql("""
						INSERT INTO notification (idempotency_key, user_id, title, content)
						VALUES (?, ?, ?, ?)
						""")
				.params(idempotencyKey, content.userId(), content.title(), content.content())
				.update(keyHolder);
		return keyHolder.getKey().longValue();
	}

	@Override
	public void setIdempotencyExpiresAt(long notificationId, LocalDateTime expiresAt) {
		jdbcClient.sql("UPDATE notification SET idempotency_expires_at = ? "
					+ "WHERE id = ? AND idempotency_expires_at IS NULL")
				.params(expiresAt, notificationId)
				.update();
	}

	@Override
	public int removeExpiredIdempotencyKeys() {
		return jdbcClient.sql("""
					UPDATE notification
					SET idempotency_key = NULL
					WHERE idempotency_key IS NOT NULL
						AND idempotency_expires_at <= CURRENT_TIMESTAMP
					""")
				.update();
	}

	private Notification mapRow(ResultSet rs, int rowNum) throws SQLException {
		return new Notification(
				rs.getLong("id"),
				rs.getString("idempotency_key"),
				rs.getObject("idempotency_expires_at", LocalDateTime.class),
				rs.getLong("user_id"),
				rs.getString("title"),
				rs.getString("content"),
				rs.getObject("created_at", LocalDateTime.class)
		);
	}
}
