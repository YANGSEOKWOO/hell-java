package com.example.performance_lab.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** 상세 조회와 조회수 */
@Repository
@RequiredArgsConstructor
public class PostDetailRepository {

    public record PostDetailRow(long id, String title, String content, String author, String thumbnailKey,
                                int likeCount, int viewCount, Instant createdAt, Instant updatedAt) {
    }

    private final JdbcClient jdbc;

    public Optional<PostDetailRow> find(long id) {
        return jdbc.sql("""
                        SELECT p.id, p.title, p.content, m.name AS author, p.thumbnail_key, p.like_count,
                               p.view_count, p.created_at, p.updated_at
                        FROM posts p JOIN members m ON m.id = p.member_id
                        WHERE p.id = ? AND p.deleted_at IS NULL
                        """)
                .param(id)
                .query((rs, n) -> new PostDetailRow(rs.getLong("id"), rs.getString("title"),
                        rs.getString("content"), rs.getString("author"), rs.getString("thumbnail_key"),
                        rs.getInt("like_count"), rs.getInt("view_count"),
                        rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant()))
                .optional();
    }

    public List<String> findTags(long postId) {
        return jdbc.sql("SELECT tag FROM post_tags WHERE post_id = ? ORDER BY tag").param(postId)
                .query(String.class).list();
    }

    /**
     * (글, 회원, 날짜)가 처음이면 기록하고 true. 이미 있으면 false.
     * 유니크 키(PK)가 중복을 막으므로 동시에 두 번 들어와도 한 번만 true다.
     * ON DUPLICATE KEY UPDATE는 Connector/J 기본 설정(found rows)에서 중복이어도 1을 돌려줘서 쓰지 않는다.
     */
    public boolean recordView(long postId, long memberId, LocalDate viewDate) {
        return jdbc.sql("""
                        INSERT IGNORE INTO post_views (post_id, member_id, view_date) VALUES (?, ?, ?)
                        """)
                .params(postId, memberId, viewDate).update() == 1;
    }

    public void incrementViewCount(long postId) {
        jdbc.sql("UPDATE posts SET view_count = view_count + 1 WHERE id = ?").param(postId).update();
    }
}
