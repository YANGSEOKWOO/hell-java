package com.example.performance_lab.repository;

import java.time.Instant;

/** 목록 한 줄 */
public record PostRow(long id, String title, String author, String thumbnailKey,
                      int likeCount, int viewCount, Instant createdAt) {
}
