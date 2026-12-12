package com.example.performance_lab.dto;

import java.time.Duration;
import java.time.Instant;

public enum Period {
    ALL(null), YEAR(Duration.ofDays(365)), WEEK(Duration.ofDays(7)), HOUR(Duration.ofHours(1));

    private final Duration length;

    Period(Duration length) {
        this.length = length;
    }

    /** 기간 시작 시각. 전체 기간이면 null */
    public Instant startFrom(Instant now) {
        return length == null ? null : now.minus(length);
    }
}
