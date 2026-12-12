package com.example.performance_lab.support.time;

import java.time.Instant;

/**
 * TSID의 앞 42비트는 2020-01-01T00:00:00Z부터 지난 밀리초, 뒤 22비트는 같은 밀리초 안의 구분 값이다.
 * 그래서 어떤 시각 "이후에 만든 글"은 그 시각의 하한 id보다 크다.
 */
public final class TsidTime {

    private static final long TSID_EPOCH_MILLIS = 1577836800000L; // 2020-01-01T00:00:00Z
    private static final int RANDOM_BITS = 22;

    private TsidTime() {
    }

    /** 그 밀리초에 만들 수 있는 가장 작은 id */
    public static long minIdAt(Instant t) {
        return (t.toEpochMilli() - TSID_EPOCH_MILLIS) << RANDOM_BITS;
    }

    /** 그 밀리초의 seq번째 id (테스트 데이터용) */
    public static long idAt(Instant t, int seq) {
        return minIdAt(t) | (seq & ((1L << RANDOM_BITS) - 1));
    }
}
