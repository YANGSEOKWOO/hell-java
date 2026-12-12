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

    /**
     * 글에 연결한다. 순서가 글 안의 사진 순서다.
     * 아직 어느 글에도 안 붙은 사진(PENDING)이나 이미 이 글의 사진만 바꾼다. 바꾼 행 수를 돌려준다.
     * UPDATE는 최신 커밋 상태를 보고 행을 잠그므로, 같은 키를 두 요청이 동시에 연결하면 뒤 요청은 0행이 된다.
     */
    public int activate(long postId, List<String> keys) {
        int updated = 0;
        for (int i = 0; i < keys.size(); i++) {
            updated += jdbc.sql("""
                            UPDATE post_images SET status = 'ACTIVE', post_id = :postId, sort_order = :order
                            WHERE file_key = :key
                              AND (status = 'PENDING' OR (status = 'ACTIVE' AND post_id = :postId))
                            """)
                    .param("postId", postId).param("order", i).param("key", keys.get(i))
                    .update();
        }
        return updated;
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

    /**
     * 기한이 지난 PENDING을 DELETED로 바꿔 정리 대상으로 선점한다. 바꾼 행 수를 돌려준다.
     * 이미 글에 연결된(ACTIVE) 사진은 조건에 걸리지 않고, 선점된 뒤의 글 저장은 연결에 실패한다.
     */
    public int expirePending(Instant pendingBefore) {
        return jdbc.sql("UPDATE post_images SET status = 'DELETED' WHERE status = 'PENDING' AND created_at <= ?")
                .param(Timestamp.from(pendingBefore)).update();
    }

    public List<String> findDeleted() {
        return jdbc.sql("SELECT file_key FROM post_images WHERE status = 'DELETED'").query(String.class).list();
    }

    /** DELETED 행만 지운다 (파일을 지운 뒤 호출) */
    public void deleteRow(String fileKey) {
        jdbc.sql("DELETE FROM post_images WHERE file_key = ? AND status = 'DELETED'").param(fileKey).update();
    }
}
