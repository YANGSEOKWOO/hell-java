package com.example.performance_lab.post;

import com.example.performance_lab.support.IntegrationTest;
import com.github.f4b6a3.tsid.Tsid;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** T4: 업로드 URL 발급과 글 저장 때 사진 연결 (AC-5, AC-10, AC-12, AC-13, AC-41). 형식·개수 검증은 ControllerValidationTest */
class PostImageIntegrationTest extends IntegrationTest {

    private static final long MB15 = 15L * 1024 * 1024;

    private long me;
    private long other;

    @BeforeEach
    void members() {
        me = fx.member("swyang");
        other = fx.member("other");
    }

    private ResultActions issue(long member, String contentType, long size) throws Exception {
        return mvc.perform(post("/images/upload-url").header("X-Member-Id", header(member))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"contentType\":\"" + contentType + "\",\"size\":" + size + "}"));
    }

    /** 업로드 URL을 받고 저장소에 실제로 올린 사진 키 */
    private String uploaded(long member) throws Exception {
        String key = JsonPath.read(issue(member, "image/png", 100).andReturn().getResponse().getContentAsString(),
                "$.fileKey");
        storage.put(key);
        return key;
    }

    private ResultActions create(List<String> keys, String thumbnail) throws Exception {
        String k = keys.stream().map(s -> "\"" + s + "\"").collect(Collectors.joining(","));
        String t = thumbnail == null ? "null" : "\"" + thumbnail + "\"";
        return mvc.perform(post("/posts").header("X-Member-Id", header(me)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"t\",\"content\":\"c\",\"tags\":[],\"imageKeys\":[" + k + "],\"thumbnailKey\":" + t + "}"));
    }

    private String imageStatus(String key) {
        return jdbc.sql("SELECT status FROM post_images WHERE file_key = ?").param(key).query(String.class).single();
    }

    private int postCount() {
        return jdbc.sql("SELECT COUNT(*) FROM posts").query(Integer.class).single();
    }

    @Test
    @DisplayName("AC-10: 업로드 URL과 파일 키를 주고 사진을 PENDING으로 기록한다. 15MB 정각은 허용")
    void issueUrl() throws Exception {
        ResultActions r = issue(me, "image/webp", MB15).andExpect(status().isOk())
                .andExpect(jsonPath("$.fileKey", startsWith("images/")))
                .andExpect(jsonPath("$.fileKey", endsWith(".webp")))
                .andExpect(jsonPath("$.uploadUrl", startsWith("https://images.local/upload/images/")));
        String key = JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.fileKey");
        assertThat(imageStatus(key)).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("업로드 URL 발급은 회원만 할 수 있다")
    void issueNeedsMember() throws Exception {
        mvc.perform(post("/images/upload-url").contentType(MediaType.APPLICATION_JSON)
                .content("{\"contentType\":\"image/png\",\"size\":1}")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("AC-5·13: 사진 10장은 저장하고 ACTIVE로 바꾼다. 썸네일을 안 주면 첫 사진")
    void tenImages() throws Exception {
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            keys.add(uploaded(me));
        }
        String id = JsonPath.read(create(keys, null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        long postId = Tsid.from(id).toLong();
        assertThat(keys).allMatch(k -> imageStatus(k).equals("ACTIVE"));
        assertThat(jdbc.sql("SELECT file_key FROM post_images WHERE post_id = ? ORDER BY sort_order")
                .param(postId).query(String.class).list()).containsExactlyElementsOf(keys);
        assertThat(jdbc.sql("SELECT thumbnail_key FROM posts WHERE id = ?").param(postId).query(String.class)
                .single()).isEqualTo(keys.getFirst());
    }

    @Test
    @DisplayName("AC-12: 저장소에 없는 키가 하나라도 있으면 400이고 아무것도 바뀌지 않는다")
    void missingFile() throws Exception {
        String ok = uploaded(me);
        String notUploaded = JsonPath.read(issue(me, "image/png", 1).andReturn().getResponse().getContentAsString(),
                "$.fileKey");
        create(List.of(ok, notUploaded), null).andExpect(status().isBadRequest());
        assertThat(postCount()).isZero();
        assertThat(imageStatus(ok)).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("AC-41: 다른 회원의 키가 섞여 있으면 400이고 아무것도 바뀌지 않는다")
    void ownership() throws Exception {
        String mine = uploaded(me);
        String theirs = uploaded(other);
        create(List.of(mine, theirs), null).andExpect(status().isBadRequest());
        assertThat(postCount()).isZero();
        assertThat(imageStatus(mine)).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("AC-41: 이미 다른 글에 쓰인 사진은 다시 쓸 수 없다")
    void alreadyUsed() throws Exception {
        String key = uploaded(me);
        create(List.of(key), null).andExpect(status().isCreated());
        create(List.of(key), null).andExpect(status().isBadRequest());
        assertThat(postCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("thumbnailKey를 주면 그 사진이 썸네일")
    void explicitThumbnail() throws Exception {
        String a = uploaded(me);
        String b = uploaded(me);
        String id = JsonPath.read(create(List.of(a, b), b).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        assertThat(jdbc.sql("SELECT thumbnail_key FROM posts WHERE id = ?").param(Tsid.from(id).toLong())
                .query(String.class).single()).isEqualTo(b);
    }
}
