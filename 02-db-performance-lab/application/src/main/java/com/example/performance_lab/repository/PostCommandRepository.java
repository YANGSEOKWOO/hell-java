package com.example.performance_lab.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.Optional;

/** 글 쓰기·수정·삭제 */
@Repository
@RequiredArgsConstructor
public class PostCommandRepository {

    private final JdbcClient jdbc;

    public void insert(long id, long memberId, String title, String content, String thumbnailKey, Instant now) {
        jdbc.sql("""
                        INSERT INTO posts (id, member_id, title, content, thumbnail_key, created_at, updated_at)
                        VALUES (:id, :memberId, :title, :content, :thumb, :now, :now)
                        """)
                .param("id", id).param("memberId", memberId).param("title", title).param("content", content)
                .param("thumb", thumbnailKey).param("now", Timestamp.from(now))
                .update();
    }

    public void update(long id, String title, String content, String thumbnailKey, Instant now) {
        jdbc.sql("""
                        UPDATE posts SET title = :title, content = :content, thumbnail_key = :thumb, updated_at = :now
                        WHERE id = :id
                        """)
                .param("id", id).param("title", title).param("content", content)
                .param("thumb", thumbnailKey).param("now", Timestamp.from(now))
                .update();
    }

    /** 소프트 삭제: 행은 남기고 삭제 시각만 기록한다 */
    public void softDelete(long id, Instant now) {
        jdbc.sql("UPDATE posts SET deleted_at = ? WHERE id = ?").params(Timestamp.from(now), id).update();
    }

    /** 삭제되지 않은 글의 작성자. 글이 없거나 삭제됐으면 empty */
    public Optional<Long> findOwner(long id) {
        return jdbc.sql("SELECT member_id FROM posts WHERE id = ? AND deleted_at IS NULL")
                .param(id).query(Long.class).optional();
    }

    public void replaceTags(long postId, Collection<String> tags) {
        jdbc.sql("DELETE FROM post_tags WHERE post_id = ?").param(postId).update();
        for (String tag : tags) {
            jdbc.sql("INSERT INTO post_tags (post_id, tag) VALUES (?, ?)").params(postId, tag).update();
        }
    }
}
