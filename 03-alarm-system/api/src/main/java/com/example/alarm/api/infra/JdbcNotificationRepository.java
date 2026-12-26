package com.example.alarm.api.infra;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

import com.example.alarm.api.domain.Notification;
import com.example.alarm.api.domain.NotificationContent;
import com.example.alarm.api.domain.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Repository
@RequiredArgsConstructor
public class JdbcNotificationRepository implements NotificationRepository {

	private static final String SELECT_COLUMNS = """
			SELECT id, idempotency_key, idempotency_expires_at,
					user_id, notification_type_id, variables, created_at
			FROM notification
			""";
	private final JdbcClient jdbcClient;
	private final ObjectMapper objectMapper;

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
		String variablesJson = objectMapper.writeValueAsString(content.variables());
		jdbcClient.sql("""
						INSERT INTO notification (idempotency_key, user_id, notification_type_id, variables)
						VALUES (?, ?, ?, ?)
						""")
				.params(idempotencyKey, content.userId(), content.notificationTypeId(), variablesJson)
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
		Map<String, Object> variables = objectMapper.readValue(
				rs.getString("variables"),
				new TypeReference<Map<String, Object>>() {
				}
		);
		return new Notification(
				rs.getLong("id"),
				rs.getString("idempotency_key"),
				rs.getObject("idempotency_expires_at", LocalDateTime.class),
				rs.getLong("user_id"),
				rs.getLong("notification_type_id"),
				variables,
				rs.getObject("created_at", LocalDateTime.class)
		);
	}
}
