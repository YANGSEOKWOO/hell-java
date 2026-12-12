package com.example.performance_lab.repository;

import com.example.performance_lab.dto.PostSort;
import com.example.performance_lab.dto.SearchType;

import java.time.Instant;

/**
 * 인덱스로 찾는 목록 조회 조건 (첫 화면, 작성자·태그 검색).
 *
 * @param untilId 이 id 미만만 본다 (첫 요청 뒤에 쓴 글 제외)
 * @param lastId  이 위치 다음부터 (첫 페이지면 null)
 */
public record PostListQuery(SearchType searchType, String keyword, PostSort sort, Instant periodStart,
                            Long lastId, Integer lastLikeCount, long untilId, int limit) {
}
