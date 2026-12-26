package com.example.alarm.api.infra;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.example.alarm.api.domain.NotificationDelivery;
import com.example.alarm.api.domain.NotificationDeliveryRepository;
import com.example.alarm.api.domain.NotificationStatus;
import com.example.alarm.api.domain.NotificationChannel;
import com.example.alarm.api.domain.PublishStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JdbcNotificationDeliveryRepository implements NotificationDeliveryRepository {

	private static final String SELECT_COLUMNS = """
			SELECT id, notification_id, notification_channel, publish_status, status,
					created_at, published_at, started_at, completed_at, retry_count, next_retry_at
			FROM notification_delivery
			""";

	private final JdbcClient jdbcClient;

	@Override
	public Optional<NotificationDelivery> findById(long id) {
		return jdbcClient.sql(SELECT_COLUMNS + "WHERE id = ?")
				.param(id)
				.query(this::mapRow)
				.optional();
	}

	@Override
	public List<NotificationDelivery> findByNotificationId(long notificationId) {
		return jdbcClient.sql(SELECT_COLUMNS + "WHERE notification_id = ? ORDER BY id")
				.param(notificationId)
				.query(this::mapRow)
				.list();
	}

	@Override
	public long insert(long notificationId, NotificationChannel notificationChannel) {
		KeyHolder keyHolder = new GeneratedKeyHolder();
		jdbcClient.sql("""
						INSERT INTO notification_delivery (
							notification_id, notification_channel, publish_status, status, next_retry_at
						)
						VALUES (?, ?, ?, ?, DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 30 SECOND))
						""")
				.params(notificationId, notificationChannel.name(),
						PublishStatus.PENDING.name(), NotificationStatus.PENDING.name())
				.update(keyHolder);
		return keyHolder.getKey().longValue();
	}

	@Override
	public int markPublished(long id, LocalDateTime publishedAt) {
		return jdbcClient.sql("""
					UPDATE notification_delivery
					SET publish_status = ?, published_at = ?, next_retry_at = NULL
					WHERE id = ? AND publish_status = ?
					""")
				.params(PublishStatus.PUBLISHED.name(), publishedAt, id, PublishStatus.PENDING.name())
				.update();
	}

	@Override
	public int scheduleRetry(long id, LocalDateTime nextRetryAt) {
		return jdbcClient.sql("""
					UPDATE notification_delivery
					SET retry_count = retry_count + 1, next_retry_at = ?
					WHERE id = ? AND publish_status = ?
					""")
				.params(nextRetryAt, id, PublishStatus.PENDING.name())
				.update();
	}

	@Override
	public List<NotificationDelivery> findDueForRetry(LocalDateTime now, int limit) {
		return jdbcClient.sql(SELECT_COLUMNS + """
					WHERE publish_status = ?
						AND next_retry_at <= ?
						AND created_at > DATE_SUB(?, INTERVAL 30 MINUTE)
					ORDER BY next_retry_at, id
					LIMIT ?
					""")
				.params(PublishStatus.PENDING.name(), now, now, limit)
				.query(this::mapRow)
				.list();
	}

	@Override
	public List<NotificationDelivery> findExpiredForRetry(LocalDateTime now, int limit) {
		return jdbcClient.sql(SELECT_COLUMNS + """
					WHERE publish_status = ?
						AND created_at <= DATE_SUB(?, INTERVAL 30 MINUTE)
					ORDER BY created_at, id
					LIMIT ?
					""")
				.params(PublishStatus.PENDING.name(), now, limit)
				.query(this::mapRow)
				.list();
	}

	@Override
	public int markRetryExhausted(long id, PublishStatus finalStatus) {
		if (finalStatus != PublishStatus.FAIL && finalStatus != PublishStatus.UNKNOWN) {
			throw new IllegalArgumentException("finalStatus must be FAIL or UNKNOWN");
		}

		return jdbcClient.sql("""
					UPDATE notification_delivery
					SET publish_status = ?, next_retry_at = NULL
					WHERE id = ? AND publish_status = ?
					""")
				.params(finalStatus.name(), id, PublishStatus.PENDING.name())
				.update();
	}

	private NotificationDelivery mapRow(ResultSet rs, int rowNum) throws SQLException {
		return new NotificationDelivery(
				rs.getLong("id"),
				rs.getLong("notification_id"),
				NotificationChannel.valueOf(rs.getString("notification_channel")),
				PublishStatus.valueOf(rs.getString("publish_status")),
				NotificationStatus.valueOf(rs.getString("status")),
				rs.getObject("created_at", LocalDateTime.class),
				rs.getObject("published_at", LocalDateTime.class),
				rs.getObject("started_at", LocalDateTime.class),
				rs.getObject("completed_at", LocalDateTime.class),
				rs.getInt("retry_count"),
				rs.getObject("next_retry_at", LocalDateTime.class)
		);
	}
}
