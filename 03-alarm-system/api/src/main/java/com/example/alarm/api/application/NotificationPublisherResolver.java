package com.example.alarm.api.application;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.example.alarm.api.domain.NotificationPublisher;
import org.springframework.stereotype.Component;

@Component
public class NotificationPublisherResolver {

	private final Map<String, NotificationPublisher> publishers;

	public NotificationPublisherResolver(List<NotificationPublisher> publisherList) {
		Map<String, NotificationPublisher> publishersByType = new HashMap<>();
		for (NotificationPublisher publisher : publisherList) {
			String type = publisher.getType();
			if (publishersByType.containsKey(type)) {
				throw new IllegalStateException("중복된 NotificationPublisher 타입: " + type);
			}
			publishersByType.put(type, publisher);
		}
		this.publishers = Map.copyOf(publishersByType);
	}

	public NotificationPublisher resolve(String type) {
		NotificationPublisher publisher = publishers.get(type);
		if (publisher == null) {
			throw new IllegalArgumentException("지원하지 않는 NotificationPublisher 타입: " + type);
		}
		return publisher;
	}
}
