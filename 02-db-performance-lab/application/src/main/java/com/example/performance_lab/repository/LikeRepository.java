package com.example.performance_lab.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 좋아요. (post_id, member_id) PK가 한 사람 한 번을 보장하고, 실제로 바뀐 경우에만 like_count를 움직인다 */
@Repository
@RequiredArgsConstructor
public class LikeRepository {

    private final JdbcClient jdbc;

    /** 새로 눌렀으면 true. 이미 눌렀으면 false (INSERT IGNORE는 중복이면 0행) */
    public boolean add(long postId, long memberId) {
        return jdbc.sql("INSERT IGNORE INTO post_likes (post_id, member_id) VALUES (?, ?)")
                .params(postId, memberId).update() == 1;
    }

    /** 눌렀던 것을 지웠으면 true */
    public boolean remove(long postId, long memberId) {
        return jdbc.sql("DELETE FROM post_likes WHERE post_id = ? AND member_id = ?")
                .params(postId, memberId).update() == 1;
    }

    /** 다른 요청과 겹쳐도 잃지 않도록 DB에서 더하고 뺀다 */
    public void changeCount(long postId, int delta) {
        jdbc.sql("UPDATE posts SET like_count = like_count + ? WHERE id = ?").params(delta, postId).update();
    }

    public int count(long postId) {
        return jdbc.sql("SELECT like_count FROM posts WHERE id = ?").param(postId).query(Integer.class).single();
    }

    public boolean postExists(long postId) {
        return jdbc.sql("SELECT EXISTS(SELECT 1 FROM posts WHERE id = ? AND deleted_at IS NULL)")
                .param(postId).query(Boolean.class).single();
    }
}
