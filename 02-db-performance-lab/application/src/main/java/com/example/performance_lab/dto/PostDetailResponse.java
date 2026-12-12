package com.example.performance_lab.dto;

import java.time.Instant;
import java.util.List;

public record PostDetailResponse(String id, String title, String content, String author, List<String> tags,
                                 List<String> imageUrls, String thumbnailUrl, int likeCount, int viewCount,
                                 Instant createdAt, Instant updatedAt) {
}
