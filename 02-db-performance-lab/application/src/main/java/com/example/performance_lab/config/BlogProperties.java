package com.example.performance_lab.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/** 값이 빠지면 서버 시작 단계에서 실패한다 (실서버에서 비밀키 없이 뜨는 것을 막는다) */
@Validated
@ConfigurationProperties("blog")
public record BlogProperties(int pageSize, @Valid Search search, @Valid CursorProps cursor, @Valid Image image) {

    /** @param rangeSize 제목·내용 검색 구간 크기(행). 요청 한 번에 한 구간만 찾는다 */
    public record Search(int rangeSize) {
    }

    public record CursorProps(@NotBlank String secret, @NotNull Duration ttl) {
    }

    public record Image(@NotBlank String baseUrl) {
    }
}
