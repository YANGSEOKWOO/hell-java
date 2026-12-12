package com.example.performance_lab.service;

import com.example.performance_lab.dto.UploadUrlRequest;
import com.example.performance_lab.dto.UploadUrlResponse;
import com.example.performance_lab.repository.ImageRepository;
import com.example.performance_lab.storage.ImageStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 업로드 URL 발급: 키 형식과 PENDING 기록. 형식·크기 검증은 ControllerValidationTest */
@ExtendWith(MockitoExtension.class)
class ImageServiceTest {

    static final Instant NOW = Instant.parse("2026-12-12T03:00:00Z");

    @Mock ImageRepository images;
    @Mock ImageStorage storage;
    ImageService service;

    @BeforeEach
    void setUp() {
        service = new ImageService(images, storage, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @ParameterizedTest(name = "{0} {1}바이트 → .{2}")
    @CsvSource({"image/jpeg, 1, jpg", "image/png, 15728640, png", "image/gif, 100, gif", "image/webp, 100, webp"})
    @DisplayName("허용 형식과 1바이트~15MB는 PENDING으로 기록하고 images/<TSID>.<확장자> 키를 준다")
    void issues(String type, long size, String ext) {
        when(storage.uploadUrl(anyString(), eq(type))).thenReturn("https://upload");
        UploadUrlResponse res = service.issue(1L, new UploadUrlRequest(type, size));

        assertThat(res.fileKey()).matches("images/[0-9A-Z]{13}\\." + ext);
        assertThat(res.uploadUrl()).isEqualTo("https://upload");
        verify(images).insertPending(res.fileKey(), 1L, NOW);
    }
}
