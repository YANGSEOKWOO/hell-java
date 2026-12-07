package com.example.performance_lab.repository;

import java.time.Instant;

/**
 * 목록 화면용 조회 결과. 본문 대신 앞 100자 요약만 담는다.
 * 본문이 잘려 있으므로 도메인 객체 Record와 따로 둔다.
 */
public record RecordSummary(
        Long id,
        String title,
        String category,
        String summary,
        Instant createdAt
) {
}
