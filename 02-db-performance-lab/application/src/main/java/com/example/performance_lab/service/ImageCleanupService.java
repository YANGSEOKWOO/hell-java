package com.example.performance_lab.service;

import com.example.performance_lab.repository.ImageRepository;
import com.example.performance_lab.storage.ImageStorage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;

/**
 * 사진 정리 배치. 글에 연결되지 않은 지 24시간 지난 PENDING과 DELETED 사진을 저장소와 DB에서 지운다.
 * 기한 지난 PENDING을 먼저 DELETED로 선점한 뒤, 저장소에서 지우고 성공한 것만 행을 지운다.
 * 실패한 행은 남아 다음 실행 때 다시 시도된다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ImageCleanupService {

    static final Duration PENDING_TTL = Duration.ofHours(24);

    private final ImageRepository images;
    private final ImageStorage storage;
    private final Clock clock;

    @Scheduled(cron = "${blog.image.cleanup-cron:0 0 4 * * *}", zone = "Asia/Seoul")
    public void run() {
        int deleted = 0;
        int failed = 0;
        images.expirePending(clock.instant().minus(PENDING_TTL));
        for (String key : images.findDeleted()) {
            try {
                storage.delete(key);
                images.deleteRow(key);
                deleted++;
            } catch (RuntimeException e) {
                failed++;
                log.warn("사진 삭제 실패, 다음 실행 때 다시 시도합니다: {}", key, e);
            }
        }
        log.info("사진 정리 완료: 삭제 {}건, 실패 {}건", deleted, failed);
    }
}
