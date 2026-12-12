package com.example.performance_lab.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 글 작성·수정 요청. 형식·길이는 여기서 막고, 사진 소유·존재 같은 DB 규칙은 서비스에서 본다 */
public record PostWriteRequest(
        @NotBlank(message = "제목은 비어 있을 수 없습니다.")
        @Size(max = 200, message = "제목은 200자 이하여야 합니다.")
        String title,

        /* 한글 50,000자 = 약 150KB. TEXT(64KB)로는 모자라 content 컬럼은 MEDIUMTEXT다 */
        @NotBlank(message = "내용은 비어 있을 수 없습니다.")
        @Size(max = 50_000, message = "내용은 50,000자 이하여야 합니다.")
        String content,

        @Size(max = 5, message = "태그는 최대 5개입니다.")
        List<@NotBlank(message = "빈 태그는 보낼 수 없습니다.")
             @Size(max = 50, message = "태그는 50자 이하여야 합니다.") String> tags,

        @Size(max = 10, message = "사진은 최대 10장입니다.")
        List<@NotBlank(message = "빈 사진 키는 보낼 수 없습니다.") String> imageKeys,

        String thumbnailKey) {

    @AssertTrue(message = "썸네일은 글의 사진 중 하나여야 합니다.")
    public boolean isThumbnailInImageKeys() {
        return thumbnailKey == null || (imageKeys != null && imageKeys.contains(thumbnailKey));
    }
}
