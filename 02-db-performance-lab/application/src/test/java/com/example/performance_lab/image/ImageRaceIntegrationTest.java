package com.example.performance_lab.image;

import com.example.performance_lab.dto.PostWriteRequest;
import com.example.performance_lab.repository.ImageRepository;
import com.example.performance_lab.service.ImageCleanupService;
import com.example.performance_lab.service.PostCommandService;
import com.example.performance_lab.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/** 사진 키를 두 요청이 동시에 쓰는 경우 (같은 키로 글 두 개, 정리 배치와 글 저장) */
class ImageRaceIntegrationTest extends IntegrationTest {

    @Autowired ImageRepository images;
    @Autowired PostCommandService commands;
    @Autowired ImageCleanupService cleanup;

    private long me;

    @BeforeEach
    void member() {
        me = fx.member("swyang");
    }

    private void image(String key, String status, Long postId, Instant createdAt) {
        jdbc.sql("INSERT INTO post_images (file_key, member_id, post_id, status, created_at) VALUES (?, ?, ?, ?, ?)")
                .params(key, me, postId, status, Timestamp.from(createdAt)).update();
        storage.put(key);
    }

    private String status(String key) {
        return jdbc.sql("SELECT status FROM post_images WHERE file_key = ?").param(key).query(String.class)
                .optional().orElse("(행 없음)");
    }

    @Test
    @DisplayName("연결: 다른 글에 이미 붙은 사진이나 삭제 대상 사진은 바꾸지 않고 0행을 돌려준다")
    void activateIsConditional() {
        image("a.png", "ACTIVE", 1L, NOW);
        image("d.png", "DELETED", null, NOW);
        image("p.png", "PENDING", null, NOW);
        assertThat(images.activate(2L, List.of("a.png", "d.png"))).isZero();
        assertThat(images.activate(2L, List.of("p.png"))).isEqualTo(1);
        assertThat(images.activate(2L, List.of("p.png"))).as("같은 글에 다시 연결(수정)").isEqualTo(1);
    }

    @Test
    @DisplayName("같은 키로 글 두 개를 동시에 저장하면 하나만 성공하고 사진은 그 글에 붙는다")
    void sameKeyConcurrently() throws Exception {
        for (int round = 0; round < 10; round++) {
            String key = "race" + round + ".png";
            image(key, "PENDING", null, NOW);
            PostWriteRequest req = new PostWriteRequest("t", "c", List.of(), List.of(key), null);

            CountDownLatch start = new CountDownLatch(1);
            Callable<Long> task = () -> {
                start.await();
                return commands.create(me, req);
            };
            ExecutorService pool = Executors.newFixedThreadPool(2);
            List<Future<Long>> results = List.of(pool.submit(task), pool.submit(task));
            start.countDown();
            int ok = 0;
            Long winner = null;
            for (Future<Long> f : results) {
                try {
                    winner = f.get();
                    ok++;
                } catch (Exception e) {
                    assertThat(e.getCause()).isInstanceOf(IllegalArgumentException.class);
                }
            }
            pool.shutdown();

            assertThat(ok).as("round %d", round).isEqualTo(1);
            assertThat(jdbc.sql("SELECT post_id FROM post_images WHERE file_key = ?").param(key)
                    .query(Long.class).single()).isEqualTo(winner);
        }
        assertThat(jdbc.sql("SELECT COUNT(*) FROM posts").query(Integer.class).single()).isEqualTo(10);
    }

    @Test
    @DisplayName("정리 배치가 기한 지난 PENDING을 먼저 DELETED로 바꿔 선점하므로, 그 뒤 저장은 실패하고 ACTIVE는 건드리지 않는다")
    void cleanupClaimsPendingFirst() {
        Instant old = NOW.minus(Duration.ofHours(25));
        image("old.png", "PENDING", null, old);
        image("used.png", "ACTIVE", 9L, old);

        assertThat(images.expirePending(NOW.minus(Duration.ofHours(24)))).isEqualTo(1);
        assertThat(status("old.png")).isEqualTo("DELETED");
        assertThat(images.activate(1L, List.of("old.png"))).isZero();

        cleanup.run();
        assertThat(status("old.png")).isEqualTo("(행 없음)");
        assertThat(status("used.png")).isEqualTo("ACTIVE");
    }
}
