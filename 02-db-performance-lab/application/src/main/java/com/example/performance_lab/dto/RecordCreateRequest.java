package com.example.performance_lab.dto;

public record RecordCreateRequest(
        String title,
        String content,
        String category
) {
}