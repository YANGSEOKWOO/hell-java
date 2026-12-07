package com.example.performance_lab.repository;

import com.example.performance_lab.domain.Record;
import com.example.performance_lab.dto.SearchScope;
import com.example.performance_lab.dto.SortOrder;

import java.util.List;
import java.util.Optional;

public interface RecordRepository {

    void save(Record record);

    Optional<Record> findById(Long id);

    /**
     * 목록 한 묶음. category·keyword가 null이면 조건을 걸지 않는다.
     * cursorId가 있으면 정렬 방향으로 그 다음 글부터 limit개를 준다.
     */
    List<RecordSummary> findPage(String category, SearchScope scope, String keyword,
                          SortOrder sort, Long cursorId, int limit);
}
