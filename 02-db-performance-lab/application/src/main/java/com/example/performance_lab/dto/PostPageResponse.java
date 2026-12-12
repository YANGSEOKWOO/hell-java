package com.example.performance_lab.dto;

import java.time.Instant;
import java.util.List;

public record PostPageResponse(List<PostSummaryResponse> items, String nextCursor, boolean hasNext,
                               boolean needMoreSearch, Instant searchedUntil, boolean reset) {
}
