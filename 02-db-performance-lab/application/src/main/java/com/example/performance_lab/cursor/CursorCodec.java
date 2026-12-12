package com.example.performance_lab.cursor;

import com.example.performance_lab.dto.Period;
import com.example.performance_lab.dto.PostSort;
import com.example.performance_lab.dto.SearchType;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.StringJoiner;
import java.util.function.Function;

/**
 * Cursor를 "본문.서명" 문자열로 바꾼다. 본문은 key=value 목록의 Base64URL, 서명은 HMAC-SHA256.
 * 서명이 맞지 않으면 조건을 믿을 수 없으므로 TAMPERED, 서명은 맞지만 기한이 지났으면 EXPIRED.
 */
public class CursorCodec {

    public enum Status { VALID, EXPIRED, TAMPERED }

    public record Decoded(Status status, Cursor cursor) {
        static Decoded tampered() {
            return new Decoded(Status.TAMPERED, null);
        }
    }

    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64D = Base64.getUrlDecoder();

    private final SecretKeySpec key;

    public CursorCodec(String secret) {
        this.key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    public String encode(Cursor c) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("st", c.searchType());
        fields.put("kw", c.keyword());
        fields.put("sort", c.sort());
        fields.put("pd", c.period());
        fields.put("ps", c.periodStart() == null ? null : c.periodStart().toEpochMilli());
        fields.put("lastId", c.lastId());
        fields.put("lastLike", c.lastLikeCount());
        fields.put("range", c.rangeUpperId());
        fields.put("until", c.untilId());
        fields.put("exp", c.expiresAt().toEpochMilli());

        StringJoiner body = new StringJoiner("&");
        fields.forEach((k, v) -> {
            if (v != null) {
                body.add(k + "=" + URLEncoder.encode(v.toString(), StandardCharsets.UTF_8));
            }
        });
        String payload = B64.encodeToString(body.toString().getBytes(StandardCharsets.UTF_8));
        return payload + "." + B64.encodeToString(sign(payload));
    }

    public Decoded decode(String token, Instant now) {
        try {
            int dot = token.indexOf('.');
            if (dot <= 0) {
                return Decoded.tampered();
            }
            String payload = token.substring(0, dot);
            byte[] signature = B64D.decode(token.substring(dot + 1));
            if (!MessageDigest.isEqual(sign(payload), signature)) {
                return Decoded.tampered();
            }
            Map<String, String> f = parse(new String(B64D.decode(payload), StandardCharsets.UTF_8));
            Cursor c = new Cursor(
                    get(f, "st", SearchType::valueOf),
                    f.get("kw"),
                    get(f, "sort", PostSort::valueOf),
                    get(f, "pd", Period::valueOf),
                    get(f, "ps", v -> Instant.ofEpochMilli(Long.parseLong(v))),
                    get(f, "lastId", Long::valueOf),
                    get(f, "lastLike", Integer::valueOf),
                    get(f, "range", Long::valueOf),
                    get(f, "until", Long::valueOf),
                    Instant.ofEpochMilli(Long.parseLong(f.get("exp"))));
            Status status = now.isAfter(c.expiresAt()) ? Status.EXPIRED : Status.VALID;
            return new Decoded(status, c);
        } catch (IllegalArgumentException | NullPointerException e) {
            return Decoded.tampered();
        }
    }

    private byte[] sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, String> parse(String body) {
        Map<String, String> map = new HashMap<>();
        for (String pair : body.split("&")) {
            int eq = pair.indexOf('=');
            map.put(pair.substring(0, eq), URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
        }
        return map;
    }

    private static <T> T get(Map<String, String> f, String k, Function<String, T> conv) {
        String v = f.get(k);
        return v == null ? null : conv.apply(v);
    }
}
