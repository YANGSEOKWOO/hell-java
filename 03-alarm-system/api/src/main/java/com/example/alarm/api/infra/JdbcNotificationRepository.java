package com.example.alarm.api.infra;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.example.alarm.api.domain.Notification;
import com.example.alarm.api.domain.NotificationContent;
import com.example.alarm.api.domain.NotificationRepository;
import com.example.alarm.api.domain.NotificationStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JdbcNotificationRepository implements NotificationRepository {

	private static final String SELECT_COLUMNS = """
			SELECT id, user_id, title, content, status, created_at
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
						INSERT INTO notification (idempotency_key, user_id, title, content, status)
						VALUES (?, ?, ?, ?, ?)
						""")
				.params(idempotencyKey, content.userId(), content.title(), content.content(),
						NotificationStatus.PENDING.name())
				.update(keyHolder);
		return keyHolder.getKey().longValue();
	}

	@Override
	public void markQueued(long id) {
		jdbcClient.sql("UPDATE notification SET queued_at = NOW() WHERE id = ? AND queued_at IS NULL")
				.param(id)
				.update();
	}

	@Override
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
				rs.getLong("user_id"),
				rs.getString("title"),
				rs.getString("content"),
				NotificationStatus.valueOf(rs.getString("status")),
				rs.getObject("created_at", LocalDateTime.class)
		);
	}
}
