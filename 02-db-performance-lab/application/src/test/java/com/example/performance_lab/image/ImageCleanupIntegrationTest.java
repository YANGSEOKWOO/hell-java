package com.example.performance_lab.image;

import com.example.performance_lab.service.ImageCleanupService;
import com.example.performance_lab.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** T6: 사진 정리 배치 (AC-16, AC-17) */
class ImageCleanupIntegrationTest extends IntegrationTest {

    @Autowired
    ImageCleanupService cleanup;

    private long me;

    @BeforeEach
    void member() {
        me = fx.member("swyang");
    }

    private String image(String key, String status, Instant createdAt) {
        jdbc.sql("INSERT INTO post_images (file_key, member_id, status, created_at) VALUES (?, ?, ?, ?)")
                .params(key, me, status, Timestamp.from(createdAt)).update();
        storage.put(key);
        return key;
    }

    private boolean rowExists(String key) {
        return jdbc.sql("SELECT EXISTS(SELECT 1 FROM post_images WHERE file_key = ?)").param(key)
                .query(Boolean.class).single();
    }

    @Test
    @DisplayName("AC-16: 24시간 지난 PENDING과 모든 DELETED는 저장소와 DB에서 지우고, 24시간 안 된 PENDING과 ACTIVE는 남긴다")
    void cleans() {
        String oldPending = image("images/old.png", "PENDING", NOW.minus(Duration.ofHours(24)));
        String freshPending = image("images/fresh.png", "PENDING", NOW.minus(Duration.ofHours(24)).plusMillis(1));
        String deleted = image("images/deleted.png", "DELETED", NOW.minusSeconds(1));
        String active = image("images/active.png", "ACTIVE", NOW.minus(Duration.ofDays(30)));

        cleanup.run();

        assertThat(rowExists(oldPending)).isFalse();
        assertThat(storage.exists(oldPending)).isFalse();
        assertThat(rowExists(deleted)).isFalse();
        assertThat(storage.exists(deleted)).isFalse();
        assertThat(rowExists(freshPending)).isTrue();
        assertThat(storage.exists(freshPending)).isTrue();
        assertThat(rowExists(active)).isTrue();
    }

    @Test
    @DisplayName("AC-17: 저장소 삭제가 실패한 사진은 행을 남겨 다음에 다시 시도하고, 나머지는 계속 지운다")
    void failureKeepsRow() {
        String broken = image("images/broken.png", "DELETED", NOW.minusSeconds(1));
        String ok = image("images/ok.png", "DELETED", NOW.minusSeconds(1));
        storage.failDeleteOf(broken);

        cleanup.run();

        assertThat(rowExists(broken)).isTrue();
        assertThat(rowExists(ok)).isFalse();
        assertThat(storage.exists(ok)).isFalse();
    }
}
