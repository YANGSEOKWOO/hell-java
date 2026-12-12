package com.example.performance_lab.post;

import com.example.performance_lab.support.IntegrationTest;
import com.github.f4b6a3.tsid.Tsid;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** T5: 글 수정·소프트 삭제 (AC-6, AC-7, AC-14, AC-15) */
class PostUpdateDeleteIntegrationTest extends IntegrationTest {

    private long me;
    private long other;

    @BeforeEach
    void members() {
        me = fx.member("swyang");
        other = fx.member("other");
    }

    private String uploaded() throws Exception {
        String key = JsonPath.read(mvc.perform(post("/images/upload-url").header("X-Member-Id", header(me))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"contentType\":\"image/png\",\"size\":1}"))
                .andReturn().getResponse().getContentAsString(), "$.fileKey");
        storage.put(key);
        return key;
    }

    private static String body(String title, List<String> tags, List<String> keys) {
        return "{\"title\":\"" + title + "\",\"content\":\"c\",\"tags\":["
                + tags.stream().map(s -> "\"" + s + "\"").collect(Collectors.joining(","))
                + "],\"imageKeys\":[" + keys.stream().map(s -> "\"" + s + "\"").collect(Collectors.joining(","))
                + "]}";
    }

    private String create(List<String> keys) throws Exception {
        return JsonPath.read(mvc.perform(post("/posts").header("X-Member-Id", header(me))
                        .contentType(MediaType.APPLICATION_JSON).content(body("처음", List.of("old"), keys)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions update(long member, String id, String body) throws Exception {
        return mvc.perform(put("/posts/" + id).header("X-Member-Id", header(member))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions remove(long member, String id) throws Exception {
        return mvc.perform(delete("/posts/" + id).header("X-Member-Id", header(member)));
    }

    private java.time.Instant instant(String column, String id) {
        return jdbc.sql("SELECT " + column + " FROM posts WHERE id = ?").param(Tsid.from(id).toLong())
                .query((rs, n) -> rs.getTimestamp(1).toInstant()).single();
    }

    private String imageStatus(String key) {
        return jdbc.sql("SELECT status FROM post_images WHERE file_key = ?").param(key).query(String.class).single();
    }

    @Test
    @DisplayName("작성자가 수정하면 제목·태그·사진을 새 내용으로 바꾸고 updated_at을 기록한다")
    void update() throws Exception {
        String id = create(List.of());
        clock.advance(Duration.ofMinutes(5));
        update(me, id, body("바뀐 제목", List.of("New"), List.of())).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));
        assertThat(jdbc.sql("SELECT title FROM posts WHERE id = ?").param(Tsid.from(id).toLong())
                .query(String.class).single()).isEqualTo("바뀐 제목");
        assertThat(instant("updated_at", id)).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
        assertThat(jdbc.sql("SELECT tag FROM post_tags WHERE post_id = ?").param(Tsid.from(id).toLong())
                .query(String.class).list()).containsExactly("new");
    }

    @Test
    @DisplayName("AC-14: 수정에서 빠진 사진은 DELETED, 남은 사진은 ACTIVE, 새 사진은 ACTIVE")
    void updateImages() throws Exception {
        String a = uploaded();
        String b = uploaded();
        String id = create(List.of(a, b));
        String c = uploaded();
        update(me, id, body("t", List.of(), List.of(b, c))).andExpect(status().isOk());
        assertThat(imageStatus(a)).isEqualTo("DELETED");
        assertThat(imageStatus(b)).isEqualTo("ACTIVE");
        assertThat(imageStatus(c)).isEqualTo("ACTIVE");
        assertThat(jdbc.sql("SELECT thumbnail_key FROM posts WHERE id = ?").param(Tsid.from(id).toLong())
                .query(String.class).single()).isEqualTo(b);
    }

    @Test
    @DisplayName("AC-6: 작성자가 아니면 수정·삭제 모두 403이고 글은 그대로")
    void forbidden() throws Exception {
        String id = create(List.of());
        update(other, id, body("남의 글", List.of(), List.of())).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        remove(other, id).andExpect(status().isForbidden());
        var row = jdbc.sql("SELECT title, deleted_at FROM posts WHERE id = ?").param(Tsid.from(id).toLong())
                .query().singleRow();
        assertThat(row.get("title")).isEqualTo("처음");
        assertThat(row.get("deleted_at")).isNull();
    }

    @Test
    @DisplayName("AC-7·15: 삭제하면 행은 남고 삭제 시각이 기록되며, 사진은 모두 DELETED")
    void softDelete() throws Exception {
        String a = uploaded();
        String id = create(List.of(a));
        clock.advance(Duration.ofMinutes(1));
        remove(me, id).andExpect(status().isNoContent());
        assertThat(instant("deleted_at", id)).isEqualTo(NOW.plus(Duration.ofMinutes(1)));
        assertThat(imageStatus(a)).isEqualTo("DELETED");
    }

    @Test
    @DisplayName("삭제된 글이나 없는 글을 수정·삭제하면 404, 비회원이면 401")
    void notFound() throws Exception {
        String id = create(List.of());
        remove(me, id).andExpect(status().isNoContent());
        remove(me, id).andExpect(status().isNotFound());
        update(me, id, body("t", List.of(), List.of())).andExpect(status().isNotFound());
        remove(me, "0AAAAAAAAAAAA").andExpect(status().isNotFound());
        mvc.perform(delete("/posts/" + id)).andExpect(status().isUnauthorized());
    }
}
