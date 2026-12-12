package com.example.performance_lab.cursor;

import com.example.performance_lab.dto.Period;
import com.example.performance_lab.dto.PostSort;
import com.example.performance_lab.dto.SearchType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class CursorCodecTest {

    private static final Instant NOW = Instant.parse("2026-12-12T03:00:00Z");
    private final CursorCodec codec = new CursorCodec("secret");

    private Cursor sample() {
        return new Cursor(SearchType.TITLE, "자바 & 스프링=1", PostSort.LIKES, Period.WEEK,
                Instant.parse("2026-12-05T03:00:00Z"), 900L, 120, 850L, 1000L, NOW.plusSeconds(1800));
    }

    @Test
    @DisplayName("인코딩한 Cursor를 디코딩하면 같은 내용이 나온다")
    void roundTrip() {
        CursorCodec.Decoded d = codec.decode(codec.encode(sample()), NOW);
        assertThat(d.status()).isEqualTo(CursorCodec.Status.VALID);
        assertThat(d.cursor()).isEqualTo(sample());
    }

    @Test
    @DisplayName("null 필드(검색 없음, 위치 없음)도 그대로 돌아온다")
    void roundTripNulls() {
        Cursor c = new Cursor(null, null, PostSort.LATEST, Period.ALL, null, null, null, null, 1000L, NOW.plusSeconds(1800));
        assertThat(codec.decode(codec.encode(c), NOW).cursor()).isEqualTo(c);
    }

    @Test
    @DisplayName("본문을 바꾸면 서명이 맞지 않아 TAMPERED (AC-36)")
    void tamperedPayload() {
        String token = codec.encode(sample());
        String payload = token.substring(0, token.indexOf('.'));
        String forged = new String(Base64.getUrlDecoder().decode(payload)).replace("lastId=900", "lastId=1");
        String forgedToken = Base64.getUrlEncoder().withoutPadding().encodeToString(forged.getBytes())
                + token.substring(token.indexOf('.'));
        assertThat(codec.decode(forgedToken, NOW).status()).isEqualTo(CursorCodec.Status.TAMPERED);
        assertThat(codec.decode(forgedToken, NOW).cursor()).isNull();
    }

    @Test
    @DisplayName("다른 키로 서명했거나 형식이 깨졌으면 TAMPERED (AC-36)")
    void wrongKeyOrGarbage() {
        String other = new CursorCodec("other").encode(sample());
        assertThat(codec.decode(other, NOW).status()).isEqualTo(CursorCodec.Status.TAMPERED);
        assertThat(codec.decode("not-a-cursor", NOW).status()).isEqualTo(CursorCodec.Status.TAMPERED);
        assertThat(codec.decode("", NOW).status()).isEqualTo(CursorCodec.Status.TAMPERED);
    }

    @Test
    @DisplayName("만료 시각 전·같은 시각은 VALID, 지나면 EXPIRED이고 조건은 남는다 (AC-36a)")
    void expiry() {
        String token = codec.encode(sample());
        Instant exp = sample().expiresAt();
        assertThat(codec.decode(token, exp.minusMillis(1)).status()).isEqualTo(CursorCodec.Status.VALID);
        assertThat(codec.decode(token, exp).status()).isEqualTo(CursorCodec.Status.VALID);
        CursorCodec.Decoded expired = codec.decode(token, exp.plusMillis(1));
        assertThat(expired.status()).isEqualTo(CursorCodec.Status.EXPIRED);
        assertThat(expired.cursor().keyword()).isEqualTo("자바 & 스프링=1");
    }
}
