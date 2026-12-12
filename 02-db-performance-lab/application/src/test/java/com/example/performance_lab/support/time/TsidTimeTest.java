package com.example.performance_lab.support.time;

import com.github.f4b6a3.tsid.Tsid;
import com.github.f4b6a3.tsid.TsidCreator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class TsidTimeTest {

    @Test
    @DisplayName("만든 id를 TSID 라이브러리로 읽으면 같은 시각이 나온다")
    void matchesLibrary() {
        Instant t = Instant.parse("2026-12-12T03:00:00.123Z");
        assertThat(Tsid.from(TsidTime.idAt(t, 5)).getInstant()).isEqualTo(t);
    }

    @Test
    @DisplayName("라이브러리가 지금 만든 id는 1초 전 하한보다 크고 1초 뒤 하한보다 작다")
    void boundsRealIds() {
        long id = TsidCreator.getTsid().toLong();
        Instant now = Instant.now();
        assertThat(id).isGreaterThan(TsidTime.minIdAt(now.minusSeconds(1)));
        assertThat(id).isLessThan(TsidTime.minIdAt(now.plusSeconds(1)));
    }
}
