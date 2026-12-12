package com.example.performance_lab.service;

import com.example.performance_lab.dto.LikeResponse;
import com.example.performance_lab.repository.LikeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 좋아요: 실제로 상태가 바뀐 경우에만 수를 움직인다 */
@ExtendWith(MockitoExtension.class)
class LikeServiceTest {

    @Mock LikeRepository likes;
    LikeService service;

    @BeforeEach
    void setUp() {
        service = new LikeService(likes);
        when(likes.postExists(10L)).thenReturn(true);
    }

    @Test
    @DisplayName("처음 누르면 +1")
    void likeNew() {
        when(likes.add(10L, 1L)).thenReturn(true);
        when(likes.count(10L)).thenReturn(6);
        assertThat(service.like(1L, 10L)).isEqualTo(new LikeResponse(true, 6));
        verify(likes).changeCount(10L, 1);
    }

    @Test
    @DisplayName("이미 눌렀으면 수를 바꾸지 않고 liked=true")
    void likeAgain() {
        when(likes.add(10L, 1L)).thenReturn(false);
        when(likes.count(10L)).thenReturn(5);
        assertThat(service.like(1L, 10L)).isEqualTo(new LikeResponse(true, 5));
        verify(likes, never()).changeCount(anyLong(), anyInt());
    }

    @Test
    @DisplayName("눌렀던 것을 취소하면 -1")
    void unlike() {
        when(likes.remove(10L, 1L)).thenReturn(true);
        when(likes.count(10L)).thenReturn(4);
        assertThat(service.unlike(1L, 10L)).isEqualTo(new LikeResponse(false, 4));
        verify(likes).changeCount(10L, -1);
    }

    @Test
    @DisplayName("누르지 않은 글을 취소하면 수를 바꾸지 않고 liked=false")
    void unlikeWithoutLike() {
        when(likes.remove(10L, 1L)).thenReturn(false);
        when(likes.count(10L)).thenReturn(5);
        assertThat(service.unlike(1L, 10L)).isEqualTo(new LikeResponse(false, 5));
        verify(likes, never()).changeCount(anyLong(), anyInt());
    }
}
