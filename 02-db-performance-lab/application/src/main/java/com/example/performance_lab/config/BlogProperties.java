package com.example.performance_lab.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("blog")
public record BlogProperties(int pageSize, Search search, CursorProps cursor, Image image) {

    /** @param rangeSize 제목·내용 검색 구간 크기(행), @param maxRanges 요청 한 번에 훑을 최대 구간 수 */
    public record Search(int rangeSize, int maxRanges) {
    }

    public record CursorProps(String secret, Duration ttl) {
    }

    public record Image(String baseUrl) {
    }
}
