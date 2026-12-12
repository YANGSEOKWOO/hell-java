package com.example.performance_lab.post;

import com.example.performance_lab.support.IntegrationTest;
import com.github.f4b6a3.tsid.Tsid;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** T8: 좋아요·취소 (AC-18, AC-19, AC-42) */
class PostLikeIntegrationTest extends IntegrationTest {

    private long me;
    private String id;

    @BeforeEach
    void setUp() {
        me = fx.member("swyang");
        id = Tsid.from(fx.post(me, NOW.minusSeconds(60)).likes(5).save()).toString();
    }

    private ResultActions like() throws Exception {
        return mvc.perform(post("/posts/" + id + "/likes").header("X-Member-Id", header(me)));
    }

    private ResultActions unlike() throws Exception {
        return mvc.perform(delete("/posts/" + id + "/likes").header("X-Member-Id", header(me)));
    }

    private int likeCount() {
        return jdbc.sql("SELECT like_count FROM posts WHERE id = ?").param(Tsid.from(id).toLong())
                .query(Integer.class).single();
    }

    @Test
    @DisplayName("AC-18·42: 좋아요를 누르면 1 오르고, 다시 눌러도 그대로이며 {liked, likeCount}를 준다")
    void likeTwice() throws Exception {
        like().andExpect(status().isOk()).andExpect(jsonPath("$.liked").value(true))
                .andExpect(jsonPath("$.likeCount").value(6));
        like().andExpect(status().isOk()).andExpect(jsonPath("$.liked").value(true))
                .andExpect(jsonPath("$.likeCount").value(6));
        assertThat(likeCount()).isEqualTo(6);
    }

    @Test
    @DisplayName("AC-19·42: 취소하면 1 내리고, 누르지 않은 글을 취소해도 그대로")
    void unlikeTwice() throws Exception {
        unlike().andExpect(status().isOk()).andExpect(jsonPath("$.liked").value(false))
                .andExpect(jsonPath("$.likeCount").value(5));
        like();
        unlike().andExpect(jsonPath("$.liked").value(false)).andExpect(jsonPath("$.likeCount").value(5));
        assertThat(likeCount()).isEqualTo(5);
    }

    @Test
    @DisplayName("비회원은 401, 삭제된 글이나 없는 글은 404")
    void errors() throws Exception {
        mvc.perform(post("/posts/" + id + "/likes")).andExpect(status().isUnauthorized());
        String gone = Tsid.from(fx.post(me, NOW.minusSeconds(30)).deleted().save()).toString();
        mvc.perform(post("/posts/" + gone + "/likes").header("X-Member-Id", header(me)))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/posts/0AAAAAAAAAAAA/likes").header("X-Member-Id", header(me)))
                .andExpect(status().isNotFound());
    }
}
