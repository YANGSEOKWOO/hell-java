package com.example.performance_lab.repository;

import java.time.Instant;

/**
 * 제목·내용 검색의 한 구간: upperId 미만 최신 rowCount행. 삭제된 글도 행으로 센다.
 *
 * @param lowId        구간에서 가장 오래된 행의 id (구간은 lowId 이상 upperId 미만)
 * @param lowCreatedAt 그 행의 작성 시각
 */
public record RangeBounds(int rowCount, Long lowId, Instant lowCreatedAt) {
}
