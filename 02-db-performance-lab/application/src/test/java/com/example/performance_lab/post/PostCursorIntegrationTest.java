package com.example.performance_lab.post;

import com.example.performance_lab.support.IntegrationTest;
import com.github.f4b6a3.tsid.Tsid;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/** T12: Cursor 이어 받기, 변조·만료 (AC-35, AC-36, AC-36a, AC-37) */
class PostCursorIntegrationTest extends IntegrationTest {

    private long author;

    @BeforeEach
    void member() {
        author = fx.member("swyang");
    }

    private static String cursorOf(ResultActions r) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.nextCursor");
    }

    private static List<String> idsOf(ResultActions r) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.items[*].id");
    }

    private ResultActions next(String cursor) throws Exception {
        return mvc.perform(get("/posts").param("cursor", cursor));
    }

    @Test
    @DisplayName("AC-35: 최신순으로 끝까지 이어 받으면 중복·누락이 없고, 첫 요청 뒤에 쓴 글은 섞이지 않는다")
    void latestChain() throws Exception {
        List<String> expected = new ArrayList<>();
        for (int i = 25; i >= 1; i--) {
            expected.add(Tsid.from(fx.post(author, NOW.minus(Duration.ofMinutes(i))).save()).toString());
        }
        expected = expected.reversed();

        ResultActions p1 = mvc.perform(get("/posts")).andExpect(jsonPath("$.items", hasSize(12)));
        clock.advance(Duration.ofSeconds(5));
        fx.post(author, NOW.plusSeconds(1)).save(); // 첫 요청 뒤에 쓴 글
        ResultActions p2 = next(cursorOf(p1)).andExpect(jsonPath("$.items", hasSize(12)));
        ResultActions p3 = next(cursorOf(p2)).andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.hasNext").value(false));

        List<String> all = new ArrayList<>(idsOf(p1));
        all.addAll(idsOf(p2));
        all.addAll(idsOf(p3));
        assertThat(all).containsExactlyElementsOf(expected);
    }

    @Test
    @DisplayName("AC-35: 좋아요순에서 같은 좋아요 수가 페이지 경계에 걸려도 중복·누락이 없다")
    void likesChainWithTies() throws Exception {
        List<String> expected = new ArrayList<>();
        for (int i = 1; i <= 20; i++) { // 좋아요 수 0~3이 섞여 동점이 많다
            fx.post(author, NOW.minus(Duration.ofMinutes(i))).likes(i % 4).save();
        }
        ResultActions p1 = mvc.perform(get("/posts").param("sort", "LIKES"));
        ResultActions p2 = next(cursorOf(p1)).andExpect(jsonPath("$.hasNext").value(false));
        List<String> all = new ArrayList<>(idsOf(p1));
        all.addAll(idsOf(p2));
        assertThat(all).hasSize(20).doesNotHaveDuplicates();
        List<Integer> likes = new ArrayList<>(JsonPath.read(p1.andReturn().getResponse().getContentAsString(),
                "$.items[*].likeCount"));
        likes.addAll(JsonPath.read(p2.andReturn().getResponse().getContentAsString(), "$.items[*].likeCount"));
        assertThat(likes).isSortedAccordingTo((a, b) -> b - a);
    }

    @Test
    @DisplayName("AC-36: 변조된 Cursor면 원래 조건과 상관없이 첫 화면 첫 페이지와 reset=true")
    void tampered() throws Exception {
        for (int i = 1; i <= 14; i++) { // etc 태그 13개 → 다음 페이지가 있다
            fx.post(author, NOW.minus(Duration.ofMinutes(i))).tags(i == 1 ? "java" : "etc").save();
        }
        String cursor = cursorOf(mvc.perform(get("/posts").param("searchType", "TAG").param("keyword", "etc")));
        String forged = cursor.substring(0, cursor.length() - 2) + (cursor.endsWith("A") ? "BB" : "AA");
        next(forged)
                .andExpect(jsonPath("$.reset").value(true))
                .andExpect(jsonPath("$.items", hasSize(12)))
                .andExpect(jsonPath("$.items[0].createdAt").value(NOW.minus(Duration.ofMinutes(1)).toString()));
    }

    @Test
    @DisplayName("AC-36a: 30분 정각은 이어 받고, 1ms 지나면 같은 조건의 첫 페이지와 reset=true")
    void expiry() throws Exception {
        List<String> etc = new ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            long id = fx.post(author, NOW.minus(Duration.ofMinutes(i))).tags(i % 2 == 0 ? "etc" : "java").save();
            if (i % 2 == 0) {
                etc.add(Tsid.from(id).toString());
            }
        }
        String cursor = cursorOf(mvc.perform(get("/posts").param("searchType", "TAG").param("keyword", "etc")));

        clock.set(NOW.plus(Duration.ofMinutes(30)));
        next(cursor).andExpect(jsonPath("$.reset").value(false))
                .andExpect(jsonPath("$.items[*].id", contains(etc.subList(12, 15).toArray())));

        clock.set(NOW.plus(Duration.ofMinutes(30)).plusMillis(1));
        next(cursor).andExpect(jsonPath("$.reset").value(true))
                .andExpect(jsonPath("$.items[*].id", contains(etc.subList(0, 12).toArray())));
    }

    @Test
    @DisplayName("AC-37: 페이지를 받을 때마다 만료가 그 시점부터 30분으로 다시 계산된다")
    void slidingExpiry() throws Exception {
        for (int i = 1; i <= 40; i++) {
            fx.post(author, NOW.minus(Duration.ofMinutes(i))).save();
        }
        String c1 = cursorOf(mvc.perform(get("/posts")));
        clock.advance(Duration.ofMinutes(20));
        String c2 = cursorOf(next(c1).andExpect(jsonPath("$.reset").value(false)));
        clock.advance(Duration.ofMinutes(20)); // 첫 Cursor 기준으로는 40분, 두 번째 기준으로는 20분
        next(c2).andExpect(jsonPath("$.reset").value(false));
        next(c1).andExpect(jsonPath("$.reset").value(true));
    }
}
