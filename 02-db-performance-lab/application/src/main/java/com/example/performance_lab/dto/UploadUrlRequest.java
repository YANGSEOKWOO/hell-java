package com.example.performance_lab.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record UploadUrlRequest(
        @NotNull(message = "contentType은 필수입니다.")
        @Pattern(regexp = "image/(jpeg|png|gif|webp)", message = "JPG, PNG, GIF, WEBP만 올릴 수 있습니다.")
        String contentType,

        @NotNull(message = "size는 필수입니다.")
        @Min(value = 1, message = "사진 크기는 1바이트 이상이어야 합니다.")
        @Max(value = 15L * 1024 * 1024, message = "사진은 15MB 이하여야 합니다.")
        Long size) {
}
