package com.example.performance_lab.service;

import com.example.performance_lab.repository.ImageRepository;
import com.example.performance_lab.repository.PostDetailRepository;
import com.example.performance_lab.repository.PostDetailRepository.PostDetailRow;
import com.example.performance_lab.storage.ImageStorage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 조회수 분기: KST 날짜 계산, 그날 처음 본 경우에만 +1. 비회원·404는 PostViewIntegrationTest */
@ExtendWith(MockitoExtension.class)
class PostDetailServiceTest {

    static final Instant NOW = Instant.parse("2026-12-12T03:00:00Z");
    static final PostDetailRow POST = new PostDetailRow(10L, "t", "c", "swyang", null, 0, 7, NOW, NOW);

    @Mock PostDetailRepository posts;
    @Mock ImageRepository images;
    @Mock ImageStorage storage;

    private PostDetailService at(Instant now) {
        return new PostDetailService(posts, images, storage, Clock.fixed(now, ZoneOffset.UTC));
    }

    @ParameterizedTest(name = "{0} → KST {1}")
    @CsvSource({"2026-12-11T15:00:00Z, 2026-12-12", "2026-12-12T14:59:59.999Z, 2026-12-12",
            "2026-12-12T15:00:00Z, 2026-12-13"})
    @DisplayName("조회 날짜는 서버 시간대와 상관없이 KST 날짜다 (UTC 15:00 = KST 자정)")
    void kstDate(Instant now, LocalDate expected) {
        when(posts.find(10L)).thenReturn(Optional.of(POST));
        at(now).read(10L, 1L);
        verify(posts).recordView(10L, 1L, expected);
    }

    @Test
    @DisplayName("그날 처음 본 회원이면 조회수를 올리고 응답에도 +1")
    void firstView() {
        when(posts.find(10L)).thenReturn(Optional.of(POST));
        when(posts.recordView(10L, 1L, LocalDate.of(2026, 12, 12))).thenReturn(true);
        assertThat(at(NOW).read(10L, 1L).viewCount()).isEqualTo(8);
        verify(posts).incrementViewCount(10L);
    }

    @Test
    @DisplayName("그날 이미 본 회원이면 올리지 않는다")
    void repeatView() {
        when(posts.find(10L)).thenReturn(Optional.of(POST));
        when(posts.recordView(10L, 1L, LocalDate.of(2026, 12, 12))).thenReturn(false);
        assertThat(at(NOW).read(10L, 1L).viewCount()).isEqualTo(7);
        verify(posts, never()).incrementViewCount(anyLong());
    }
}
