package com.example.performance_lab.dto;

import java.time.Instant;

public record PostSummaryResponse(String id, String title, String author, String thumbnailUrl,
                                  int likeCount, int viewCount, Instant createdAt) {
}
