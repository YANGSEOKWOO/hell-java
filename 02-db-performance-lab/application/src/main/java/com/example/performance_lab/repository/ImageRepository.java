package com.example.performance_lab.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

/** post_images: 사진 키별 상태 (PENDING → ACTIVE → DELETED) */
@Repository
@RequiredArgsConstructor
public class ImageRepository {

    public record ImageRow(String fileKey, long memberId, Long postId, String status) {
    }

    private final JdbcClient jdbc;

    public void insertPending(String fileKey, long memberId, Instant now) {
        jdbc.sql("INSERT INTO post_images (file_key, member_id, status, created_at) VALUES (?, ?, 'PENDING', ?)")
                .params(fileKey, memberId, Timestamp.from(now)).update();
    }

    public List<ImageRow> findByKeys(Collection<String> keys) {
        if (keys.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT file_key, member_id, post_id, status FROM post_images WHERE file_key IN (:keys)")
                .param("keys", keys)
                .query((rs, n) -> new ImageRow(rs.getString("file_key"), rs.getLong("member_id"),
                        rs.getObject("post_id", Long.class), rs.getString("status")))
                .list();
    }

    /** 글에 연결한다. 순서가 글 안의 사진 순서다 */
    public void activate(long postId, List<String> keys) {
        for (int i = 0; i < keys.size(); i++) {
            jdbc.sql("UPDATE post_images SET status = 'ACTIVE', post_id = ?, sort_order = ? WHERE file_key = ?")
                    .params(postId, i, keys.get(i)).update();
        }
    }

    /** 글의 사진 중 keep에 없는 것을 삭제 대상으로 */
    public void markDeletedExcept(long postId, Collection<String> keep) {
        if (keep.isEmpty()) {
            markAllDeleted(postId);
            return;
        }
        jdbc.sql("""
                        UPDATE post_images SET status = 'DELETED'
                        WHERE post_id = :postId AND status = 'ACTIVE' AND file_key NOT IN (:keep)
                        """)
                .param("postId", postId).param("keep", keep).update();
    }

    public void markAllDeleted(long postId) {
        jdbc.sql("UPDATE post_images SET status = 'DELETED' WHERE post_id = ? AND status = 'ACTIVE'")
                .param(postId).update();
    }

    public List<String> findActiveKeys(long postId) {
        return jdbc.sql("SELECT file_key FROM post_images WHERE post_id = ? AND status = 'ACTIVE' ORDER BY sort_order")
                .param(postId).query(String.class).list();
    }

    /** 정리 대상: 기한이 지난 PENDING과 모든 DELETED */
    public List<String> findCleanupTargets(Instant pendingBefore) {
        return jdbc.sql("""
                        SELECT file_key FROM post_images
                        WHERE (status = 'PENDING' AND created_at <= ?) OR status = 'DELETED'
                        """)
                .param(Timestamp.from(pendingBefore)).query(String.class).list();
    }

    public void deleteRow(String fileKey) {
        jdbc.sql("DELETE FROM post_images WHERE file_key = ?").param(fileKey).update();
    }
}
