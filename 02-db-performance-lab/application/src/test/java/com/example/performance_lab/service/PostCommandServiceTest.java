package com.example.performance_lab.service;

import com.example.performance_lab.dto.PostWriteRequest;
import com.example.performance_lab.exception.ForbiddenException;
import com.example.performance_lab.exception.NotFoundException;
import com.example.performance_lab.repository.ImageRepository;
import com.example.performance_lab.repository.ImageRepository.ImageRow;
import com.example.performance_lab.repository.PostCommandRepository;
import com.example.performance_lab.storage.ImageStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 글 작성·수정·삭제 서비스: 정규화, 사진 사용 가능 여부, 권한. 입력 형식은 ControllerValidationTest */
@ExtendWith(MockitoExtension.class)
class PostCommandServiceTest {

    static final Instant NOW = Instant.parse("2026-12-12T03:00:00Z");
    static final long ME = 1L;
    static final long POST = 100L;

    @Mock PostCommandRepository posts;
    @Mock ImageRepository images;
    @Mock ImageStorage storage;
    PostCommandService service;

    @BeforeEach
    void setUp() {
        service = new PostCommandService(posts, images, storage, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    static PostWriteRequest req(String title, List<String> tags, List<String> keys, String thumb) {
        return new PostWriteRequest(title, "본문", tags, keys, thumb);
    }

    static PostWriteRequest simple() {
        return req("제목", List.of(), List.of(), null);
    }

    private void usable(String... keys) {
        when(images.findByKeys(any())).thenReturn(
                Arrays.stream(keys).map(k -> new ImageRow(k, ME, null, "PENDING")).toList());
        for (String k : keys) {
            when(storage.exists(k)).thenReturn(true);
        }
    }

    // ---- 정규화 ----

    @Test
    @DisplayName("태그는 소문자·양옆 공백 제거 후 중복을 합친다")
    void tagsNormalize() {
        assertThat(PostCommandService.normalizeTags(List.of(" Java ", "JAVA", "Spring")))
                .containsExactly("java", "spring");
    }

    @Test
    @DisplayName("같은 사진 키를 두 번 보내면 하나로 합친다")
    void imageKeysDedupe() {
        assertThat(PostCommandService.normalize(req("t", null, List.of("k1", "k2", "k1"), null)).imageKeys())
                .containsExactly("k1", "k2");
    }

    // ---- 작성 ----

    @Test
    @DisplayName("작성: 제목 양옆 공백을 지우고, 썸네일이 없으면 첫 사진, 사진은 순서대로 ACTIVE")
    void create() {
        usable("k1", "k2");
        when(images.activate(anyLong(), eq(List.of("k1", "k2")))).thenReturn(2);
        long id = service.create(ME, req("  제목  ", List.of(" Java ", "java", "Spring"), List.of("k1", "k2"), null));

        verify(posts).insert(eq(id), eq(ME), eq("제목"), eq("본문"), eq("k1"), eq(NOW));
        verify(posts).replaceTags(eq(id), argThat(t -> List.copyOf(t).equals(List.of("java", "spring"))));
        verify(images).activate(id, List.of("k1", "k2"));
    }

    // ---- 사진 사용 가능 여부 ----

    static Stream<Arguments> unusableImages() {
        return Stream.of(
                Arguments.of("DB에 없는 키", null),
                Arguments.of("다른 회원의 키", new ImageRow("k1", 2L, null, "PENDING")),
                Arguments.of("다른 글에 붙은 사진", new ImageRow("k1", ME, 999L, "ACTIVE")),
                Arguments.of("삭제 대상 사진", new ImageRow("k1", ME, null, "DELETED")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unusableImages")
    @DisplayName("쓸 수 없는 사진이면 400이고 글을 저장하지 않는다")
    void unusableImage(String name, ImageRow row) {
        when(images.findByKeys(any())).thenReturn(row == null ? List.of() : List.of(row));
        assertThatThrownBy(() -> service.create(ME, req("t", null, List.of("k1"), null)))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(posts);
        verify(images, never()).activate(anyLong(), any());
    }

    @Test
    @DisplayName("발급만 받고 저장소에 올리지 않은 사진이면 400")
    void notUploaded() {
        when(images.findByKeys(any())).thenReturn(List.of(new ImageRow("k1", ME, null, "PENDING")));
        when(storage.exists("k1")).thenReturn(false);
        assertThatThrownBy(() -> service.create(ME, req("t", null, List.of("k1"), null)))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(posts);
    }

    @Test
    @DisplayName("검사 뒤 다른 요청이 사진을 가져가 연결 행 수가 모자라면 400 (트랜잭션 롤백)")
    void lostRace() {
        usable("k1");
        when(images.activate(anyLong(), eq(List.of("k1")))).thenReturn(0);
        assertThatThrownBy(() -> service.create(ME, req("t", null, List.of("k1"), null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- 수정·삭제 ----

    @Test
    @DisplayName("수정: 이 글에 이미 붙은 사진은 다시 쓸 수 있고, 빠진 사진을 먼저 DELETED로 바꾼 뒤 연결한다")
    void update() {
        when(posts.findOwner(POST)).thenReturn(Optional.of(ME));
        when(images.findByKeys(any())).thenReturn(List.of(
                new ImageRow("old", ME, POST, "ACTIVE"), new ImageRow("new", ME, null, "PENDING")));
        when(storage.exists(any())).thenReturn(true);
        when(images.activate(POST, List.of("old", "new"))).thenReturn(2);

        service.update(ME, POST, req("t", null, List.of("old", "new"), "new"));

        InOrder order = inOrder(posts, images);
        order.verify(posts).update(POST, "t", "본문", "new", NOW);
        order.verify(images).markDeletedExcept(POST, List.of("old", "new"));
        order.verify(images).activate(POST, List.of("old", "new"));
    }

    @Test
    @DisplayName("수정·삭제: 글이 없거나 삭제됐으면 404")
    void missingPost() {
        when(posts.findOwner(POST)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.update(ME, POST, simple())).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.delete(ME, POST)).isInstanceOf(NotFoundException.class);
        verify(posts, never()).softDelete(anyLong(), any());
    }

    @Test
    @DisplayName("수정·삭제: 작성자가 아니면 403이고 아무것도 바꾸지 않는다")
    void notOwner() {
        when(posts.findOwner(POST)).thenReturn(Optional.of(2L));
        assertThatThrownBy(() -> service.update(ME, POST, simple())).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.delete(ME, POST)).isInstanceOf(ForbiddenException.class);
        verify(posts, never()).update(anyLong(), any(), any(), any(), any());
        verify(posts, never()).softDelete(anyLong(), any());
        verifyNoInteractions(images);
    }

    @Test
    @DisplayName("삭제: 소프트 삭제하고 사진을 모두 DELETED로")
    void delete() {
        when(posts.findOwner(POST)).thenReturn(Optional.of(ME));
        service.delete(ME, POST);
        verify(posts).softDelete(POST, NOW);
        verify(images).markAllDeleted(POST);
    }
}
