package com.example.performance_lab.dto;

import com.example.performance_lab.repository.RecordSummary;
import com.github.f4b6a3.tsid.Tsid;

import java.time.Instant;

/** 목록 카드 한 장. 본문 대신 앞 100자 요약만 싣는다. */
public record RecordSummaryResponse(
        String id,
        String title,
        String category,
        String summary,
        Instant createdAt
) {
    public static RecordSummaryResponse from(RecordSummary summary) {
        return new RecordSummaryResponse(
                Tsid.from(summary.id()).toString(),
                summary.title(),
                summary.category(),
                summary.summary(),
                summary.createdAt());
    }
}
