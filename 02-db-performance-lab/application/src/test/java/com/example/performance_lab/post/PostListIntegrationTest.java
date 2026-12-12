package com.example.performance_lab.post;

import com.example.performance_lab.support.IntegrationTest;
import com.github.f4b6a3.tsid.Tsid;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** T9: 첫 화면 목록 (AC-8 일부, AC-23, AC-24, AC-25, AC-38) */
class PostListIntegrationTest extends IntegrationTest {

    private long author;

    @BeforeEach
    void member() {
        author = fx.member("swyang");
    }

    private List<String> postsEveryMinute(int count) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(Tsid.from(fx.post(author, NOW.minus(Duration.ofMinutes(count - i))).save()).toString());
        }
        return ids.reversed(); // 최신순
    }

    @Test
    @DisplayName("AC-23: 13개면 최신순 12개와 hasNext=true, nextCursor를 준다")
    void firstPageHasNext() throws Exception {
        List<String> latest = postsEveryMinute(13);
        mvc.perform(get("/posts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(12)))
                .andExpect(jsonPath("$.items[*].id", contains(latest.subList(0, 12).toArray())))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.nextCursor", notNullValue()))
                .andExpect(jsonPath("$.needMoreSearch").value(false))
                .andExpect(jsonPath("$.searchedUntil", nullValue()))
                .andExpect(jsonPath("$.reset").value(false));
    }

    @Test
    @DisplayName("AC-23: 12개 이하면 hasNext=false, nextCursor=null")
    void lastPage() throws Exception {
        postsEveryMinute(12);
        mvc.perform(get("/posts"))
                .andExpect(jsonPath("$.items", hasSize(12)))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.nextCursor", nullValue()));
    }

    @Test
    @DisplayName("AC-24: 좋아요순은 좋아요 수 내림차순, 같으면 최신 글 먼저")
    void likesOrder() throws Exception {
        long a = fx.post(author, NOW.minusSeconds(30)).likes(5).save();
        long b = fx.post(author, NOW.minusSeconds(20)).likes(9).save();
        long c = fx.post(author, NOW.minusSeconds(10)).likes(5).save();
        mvc.perform(get("/posts").param("sort", "LIKES"))
                .andExpect(jsonPath("$.items[*].id",
                        contains(Tsid.from(b).toString(), Tsid.from(c).toString(), Tsid.from(a).toString())));
    }

    @Test
    @DisplayName("AC-25: 최근 1시간은 시작 시각과 같은 글을 포함하고 그보다 1ms 이른 글은 뺀다")
    void periodBoundary() throws Exception {
        long inside = fx.post(author, NOW.minus(Duration.ofHours(1))).save();
        fx.post(author, NOW.minus(Duration.ofHours(1)).minusMillis(1)).save();
        mvc.perform(get("/posts").param("period", "HOUR"))
                .andExpect(jsonPath("$.items[*].id", contains(Tsid.from(inside).toString())));
        mvc.perform(get("/posts").param("period", "ALL"))
                .andExpect(jsonPath("$.items", hasSize(2)));
    }

    @Test
    @DisplayName("AC-25: 최근 일주일과 지난 1년 경계")
    void weekAndYear() throws Exception {
        fx.post(author, NOW.minus(Duration.ofDays(7))).save();
        fx.post(author, NOW.minus(Duration.ofDays(7)).minusMillis(1)).save();
        fx.post(author, NOW.minus(Duration.ofDays(365)).minusMillis(1)).save();
        mvc.perform(get("/posts").param("period", "WEEK")).andExpect(jsonPath("$.items", hasSize(1)));
        mvc.perform(get("/posts").param("period", "YEAR")).andExpect(jsonPath("$.items", hasSize(2)));
    }

    @Test
    @DisplayName("AC-8: 삭제된 글은 목록에 나오지 않는다")
    void deletedExcluded() throws Exception {
        long alive = fx.post(author, NOW.minusSeconds(20)).save();
        fx.post(author, NOW.minusSeconds(10)).deleted().save();
        mvc.perform(get("/posts"))
                .andExpect(jsonPath("$.items[*].id", contains(Tsid.from(alive).toString())));
    }

    @Test
    @DisplayName("AC-38: 항목에 작성자 이름, 제목, 썸네일 URL, 좋아요 수, 조회수, 작성 시각을 담는다")
    void itemFields() throws Exception {
        fx.post(author, NOW.minusSeconds(10)).title("인덱스").likes(3).views(7).thumbnail("images/a.png").save();
        fx.post(author, NOW.minusSeconds(20)).save();
        mvc.perform(get("/posts"))
                .andExpect(jsonPath("$.items[0].author").value("swyang"))
                .andExpect(jsonPath("$.items[0].title").value("인덱스"))
                .andExpect(jsonPath("$.items[0].thumbnailUrl").value("https://images.local/images/a.png"))
                .andExpect(jsonPath("$.items[0].likeCount").value(3))
                .andExpect(jsonPath("$.items[0].viewCount").value(7))
                .andExpect(jsonPath("$.items[0].createdAt").value("2026-12-12T02:59:50Z"))
                .andExpect(jsonPath("$.items[1].thumbnailUrl", nullValue()));
    }
}
