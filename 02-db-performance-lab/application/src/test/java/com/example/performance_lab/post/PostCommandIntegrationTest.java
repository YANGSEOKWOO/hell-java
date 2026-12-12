package com.example.performance_lab.post;

import com.example.performance_lab.support.IntegrationTest;
import com.github.f4b6a3.tsid.Tsid;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** T3: 글 작성 (AC-1, AC-2, AC-4, AC-9). 입력 검증은 ControllerValidationTest */
class PostCommandIntegrationTest extends IntegrationTest {

    private long me;

    @BeforeEach
    void member() {
        me = fx.member("swyang");
    }

    static String body(String title, String content, List<String> tags) {
        String t = tags.stream().map(s -> "\"" + s + "\"").reduce((a, b) -> a + "," + b).orElse("");
        return "{\"title\":\"" + title + "\",\"content\":\"" + content + "\",\"tags\":[" + t + "],\"imageKeys\":[]}";
    }

    private ResultActions create(String body) throws Exception {
        return mvc.perform(post("/posts").header("X-Member-Id", header(me))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private int postCount() {
        return jdbc.sql("SELECT COUNT(*) FROM posts").query(Integer.class).single();
    }

    private List<String> tagsOf(String id) {
        return jdbc.sql("SELECT tag FROM post_tags WHERE post_id = ? ORDER BY tag")
                .param(Tsid.from(id).toLong()).query(String.class).list();
    }

    @Test
    @DisplayName("AC-1·9: 회원이 글을 쓰면 201과 id를 주고, 사진이 없으면 썸네일은 null")
    void create() throws Exception {
        ResultActions r = create(body("인덱스 정리", "본문", List.of("mysql")))
                .andExpect(status().isCreated());
        String id = JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id");
        var row = jdbc.sql("SELECT member_id, title, thumbnail_key, created_at FROM posts WHERE id = ?")
                .param(Tsid.from(id).toLong()).query().singleRow();
        assertThat(row.get("member_id")).isEqualTo(me);
        assertThat(row.get("title")).isEqualTo("인덱스 정리");
        assertThat(row.get("thumbnail_key")).isNull();
        assertThat(tagsOf(id)).containsExactly("mysql");
    }

    @Test
    @DisplayName("AC-2: X-Member-Id가 없거나 없는 회원이면 401")
    void unauthorized() throws Exception {
        mvc.perform(post("/posts").contentType(MediaType.APPLICATION_JSON).content(body("t", "c", List.of())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(post("/posts").header("X-Member-Id", header(me + 1))
                        .contentType(MediaType.APPLICATION_JSON).content(body("t", "c", List.of())))
                .andExpect(status().isUnauthorized());
        assertThat(postCount()).isZero();
    }

    @Test
    @DisplayName("AC-4·40: 태그는 소문자·양옆 공백 제거로 저장하고, 정규화 뒤 중복은 하나로 합친다")
    void tagNormalize() throws Exception {
        ResultActions r = create(body("t", "c", List.of(" Java ", "java", "Spring"))).andExpect(status().isCreated());
        assertThat(tagsOf(JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id")))
                .containsExactly("java", "spring");
    }
}
