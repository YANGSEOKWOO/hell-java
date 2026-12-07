package com.example.performance_lab.service;

import com.example.performance_lab.domain.Record;
import com.example.performance_lab.exception.RecordNotFoundException;
import com.example.performance_lab.repository.RecordRepository;
import com.example.performance_lab.repository.RecordSummary;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.performance_lab.dto.RecordPageResponse;
import com.example.performance_lab.dto.RecordSummaryResponse;
import com.example.performance_lab.dto.SearchScope;
import com.example.performance_lab.dto.SortOrder;
import com.github.f4b6a3.tsid.Tsid;

import java.time.Clock;
import java.util.List;

@Service
@RequiredArgsConstructor
public class RecordService {

    private final RecordRepository recordRepository;
    private final Clock clock;

    public Record createRecord(String title, String content, String category){
            Record record = Record.create(title, content, category, clock);
            recordRepository.save(record);
            return record;
        };
    public Record getRecord(Long id){
        return recordRepository.findById(id).orElseThrow(() -> new RecordNotFoundException(id));

    }

    private static final int PAGE_SIZE = 12;

    /** 목록 한 묶음(12개). 13개를 읽어서 13번째가 있으면 다음 묶음이 있다고 본다. */
    public RecordPageResponse listRecords(String category, SearchScope scope, String q,
                                          SortOrder sort, String cursor) {
        String cat = blankToNull(category);
        String keyword = blankToNull(q);
        if (keyword != null && keyword.length() < 2) {
            throw new IllegalArgumentException("검색어는 2자 이상이어야 합니다.");
        }
        SearchScope searchScope = scope == null ? SearchScope.TITLE : scope;
        SortOrder sortOrder = sort == null ? SortOrder.LATEST : sort;
        Long cursorId = cursor == null || cursor.isBlank() ? null : Tsid.from(cursor).toLong();

        List<RecordSummary> rows = recordRepository.findPage(cat, searchScope, keyword, sortOrder, cursorId, PAGE_SIZE + 1);
        boolean hasNext = rows.size() > PAGE_SIZE;
        List<RecordSummary> page = hasNext ? rows.subList(0, PAGE_SIZE) : rows;

        String nextCursor = hasNext ? Tsid.from(page.getLast().id()).toString() : null;
        return new RecordPageResponse(page.stream().map(RecordSummaryResponse::from).toList(), nextCursor);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
