package com.example.performance_lab.dto;

import java.util.List;

/** nextCursor가 null이면 더 볼 글이 없다. */
public record RecordPageResponse(List<RecordSummaryResponse> items, String nextCursor) {
}
