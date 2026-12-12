package com.example.performance_lab.support;

import com.example.performance_lab.support.time.TsidTime;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

/** 테스트 데이터를 SQL로 직접 넣는다. id는 작성 시각으로 만든 TSID라 시간 순서와 같다. */
public class Fixtures {

    private final JdbcClient jdbc;
    private final AtomicInteger seq = new AtomicInteger();

    public Fixtures(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long member(String name) {
        long id = TsidTime.idAt(Instant.parse("2020-06-01T00:00:00Z"), seq.incrementAndGet());
        jdbc.sql("INSERT INTO members (id, name) VALUES (?, ?)").params(id, name).update();
        return id;
    }

    public PostBuilder post(long memberId, Instant createdAt) {
        return new PostBuilder(memberId, createdAt);
    }

    public class PostBuilder {
        private final long memberId;
        private final Instant createdAt;
        private String title = "제목";
        private String content = "내용";
        private int likes;
        private int views;
        private String thumbnailKey;
        private boolean deleted;
        private String[] tags = {};

        PostBuilder(long memberId, Instant createdAt) {
            this.memberId = memberId;
            this.createdAt = createdAt;
        }

        public PostBuilder title(String v) { this.title = v; return this; }
        public PostBuilder content(String v) { this.content = v; return this; }
        public PostBuilder likes(int v) { this.likes = v; return this; }
        public PostBuilder views(int v) { this.views = v; return this; }
        public PostBuilder thumbnail(String v) { this.thumbnailKey = v; return this; }
        public PostBuilder deleted() { this.deleted = true; return this; }
        public PostBuilder tags(String... v) { this.tags = v; return this; }

        public long save() {
            long id = TsidTime.idAt(createdAt, seq.incrementAndGet());
            Timestamp at = Timestamp.from(createdAt);
            jdbc.sql("""
                    INSERT INTO posts (id, member_id, title, content, thumbnail_key, like_count, view_count,
                                       created_at, updated_at, deleted_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """)
                    .params(id, memberId, title, content, thumbnailKey, likes, views, at, at,
                            deleted ? at : null)
                    .update();
            for (String t : tags) {
                jdbc.sql("INSERT INTO post_tags (post_id, tag) VALUES (?, ?)").params(id, t).update();
            }
            return id;
        }
    }
}
