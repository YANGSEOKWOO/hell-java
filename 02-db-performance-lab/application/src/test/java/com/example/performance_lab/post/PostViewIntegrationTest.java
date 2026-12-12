package com.example.performance_lab.post;

import com.example.performance_lab.support.IntegrationTest;
import com.github.f4b6a3.tsid.Tsid;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** T7: 상세 조회와 조회수 (AC-8, AC-20, AC-21, AC-22) */
class PostViewIntegrationTest extends IntegrationTest {

    private long me;
    private long reader;
    private String id;

    @BeforeEach
    void setUp() {
        me = fx.member("swyang");
        reader = fx.member("reader");
        id = Tsid.from(fx.post(me, NOW.minusSeconds(60)).title("제목").content("본문").views(7)
                .tags("java").save()).toString();
    }

    private ResultActions view(Long member) throws Exception {
        var req = get("/posts/" + id);
        if (member != null) {
            req.header("X-Member-Id", header(member));
        }
        return mvc.perform(req);
    }

    private int views() {
        return jdbc.sql("SELECT view_count FROM posts WHERE id = ?").param(Tsid.from(id).toLong())
                .query(Integer.class).single();
    }

    @Test
    @DisplayName("상세는 본문·작성자·태그·사진·시각을 돌려준다")
    void detail() throws Exception {
        view(null).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.title").value("제목"))
                .andExpect(jsonPath("$.content").value("본문"))
                .andExpect(jsonPath("$.author").value("swyang"))
                .andExpect(jsonPath("$.tags", contains("java")))
                .andExpect(jsonPath("$.imageUrls", empty()))
                .andExpect(jsonPath("$.thumbnailUrl", nullValue()))
                .andExpect(jsonPath("$.likeCount").value(0))
                .andExpect(jsonPath("$.createdAt").value(NOW.minusSeconds(60).toString()))
                .andExpect(jsonPath("$.updatedAt").value(NOW.minusSeconds(60).toString()));
    }

    @Test
    @DisplayName("AC-20: 회원이 처음 조회하면 조회수가 1 오르고 응답에도 반영된다")
    void firstView() throws Exception {
        view(reader).andExpect(jsonPath("$.viewCount").value(8));
    }

    @Test
    @DisplayName("AC-21: 같은 KST 날짜(23:59:59.999 KST까지)에는 다시 세지 않고, 00:00 KST부터 다시 센다")
    void kstDay() throws Exception {
        view(reader); // 2026-12-12 12:00 KST
        clock.set(Instant.parse("2026-12-12T14:59:59.999Z")); // 12-12 23:59:59.999 KST
        view(reader).andExpect(jsonPath("$.viewCount").value(8));
        clock.set(Instant.parse("2026-12-12T15:00:00Z")); // 12-13 00:00 KST
        view(reader).andExpect(jsonPath("$.viewCount").value(9));
    }

    @Test
    @DisplayName("AC-21: 회원마다 따로 센다")
    void perMember() throws Exception {
        view(reader);
        view(me);
        org.assertj.core.api.Assertions.assertThat(views()).isEqualTo(9);
    }

    @Test
    @DisplayName("AC-22: 비회원 조회는 글을 주지만 세지 않는다")
    void guest() throws Exception {
        view(null).andExpect(status().isOk()).andExpect(jsonPath("$.viewCount").value(7));
        org.assertj.core.api.Assertions.assertThat(views()).isEqualTo(7);
    }

    @Test
    @DisplayName("AC-8: 삭제된 글이나 없는 글은 404")
    void deleted() throws Exception {
        String gone = Tsid.from(fx.post(me, NOW.minusSeconds(30)).deleted().save()).toString();
        mvc.perform(get("/posts/" + gone)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/posts/0AAAAAAAAAAAA")).andExpect(status().isNotFound());
        mvc.perform(get("/posts/not-a-tsid")).andExpect(status().isNotFound());
    }
}
