package com.example.performance_lab.dto;

import com.example.performance_lab.domain.Record;
import com.github.f4b6a3.tsid.Tsid;

import java.time.Instant;

public record RecordResponse(
        String id,
        String title,
        String content,
        String category,
        Instant createdAt
) {
    public static RecordResponse from(Record record) {
        return new RecordResponse(
                Tsid.from(record.getId()).toString(),
                record.getTitle(),
                record.getContent(),
                record.getCategory(),
                record.getCreatedAt());
        }
    }
}