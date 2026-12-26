package com.example.alarm.api.infra;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

import com.example.alarm.api.domain.NotificationType;
import com.example.alarm.api.domain.NotificationTypeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JdbcNotificationTypeRepository implements NotificationTypeRepository {

	private final JdbcClient jdbcClient;

	@Override
	public Optional<NotificationType> findByCode(String code) {
		return jdbcClient.sql("SELECT id, code, description FROM notification_type WHERE code = ?")
				.param(code)
				.query(this::mapRow)
				.optional();
	}

	@Override
	public Optional<NotificationType> findById(long id){
		return jdbcClient.sql("SELECT id, code, description FROM notification_type WHERE id = ?")
				.param(id)
				.query(this::mapRow)
				.optional();
	}

	private NotificationType mapRow(ResultSet rs, int rowNum) throws SQLException {
		return new NotificationType(
				rs.getLong("id"),
				rs.getString("code"),
				rs.getString("description")
		);
	}
}
