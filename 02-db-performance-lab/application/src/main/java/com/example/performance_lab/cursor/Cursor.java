package com.example.performance_lab.cursor;

import com.example.performance_lab.dto.Period;
import com.example.performance_lab.dto.PostSort;
import com.example.performance_lab.dto.SearchType;

import java.time.Instant;

/**
 * 다음 페이지를 이어 받기 위한 위치와 조회 조건.
 *
 * @param period        고른 기간. 만료된 Cursor로 첫 페이지를 다시 줄 때 시작 시각을 새로 계산한다
 * @param periodStart   기간 시작 시각(첫 요청 때 계산해 고정). 전체 기간이면 null
 * @param lastId        마지막으로 준 글 id. 첫 페이지면 null
 * @param lastLikeCount 좋아요순일 때 마지막 글의 좋아요 수
 * @param rangeUpperId  제목·내용 검색에서 지금 구간의 시작(이 id 미만부터 1만 행). 첫 구간이면 null
 * @param untilId       첫 요청 시점의 id 상한(미포함). 이후에 쓰인 글은 섞지 않는다
 * @param expiresAt     만료 시각. 페이지를 줄 때마다 새로 계산한다
 */
public record Cursor(SearchType searchType, String keyword, PostSort sort, Period period, Instant periodStart,
                     Long lastId, Integer lastLikeCount, Long rangeUpperId, Long untilId,
                     Instant expiresAt) {
}
