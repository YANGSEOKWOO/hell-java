package com.example.performance_lab.post;

import com.example.performance_lab.support.IntegrationTest;
import com.github.f4b6a3.tsid.Tsid;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/**
 * T11: 제목·내용 구간 LIKE (AC-28, AC-29, AC-30, AC-31).
 * 글 1~20번을 1분 간격으로 쓰고, 구간 5행·페이지 3개로 줄여 경계를 본다. 요청 한 번에 한 구간만 찾는다.
 * 구간(최신부터): R1 = 20~16, R2 = 15~11, R3 = 10~6, R4 = 5~1
 */
@TestPropertySource(properties = {"blog.page-size=3", "blog.search.range-size=5"})
class PostRangeSearchIntegrationTest extends IntegrationTest {

    private long author;
    private final Map<Integer, Long> ids = new HashMap<>();

    @BeforeEach
    void member() {
        author = fx.member("swyang");
    }

    private Instant at(int n) {
        return NOW.minus(Duration.ofMinutes(100 - n));
    }

    /** 1~20번 글을 쓰고, 지정한 번호만 설정을 바꾼다 */
    private void posts(Map<Integer, Consumer<com.example.performance_lab.support.Fixtures.PostBuilder>> custom) {
        for (int n = 1; n <= 20; n++) {
            var b = fx.post(author, at(n)).title("글 " + n);
            if (custom.containsKey(n)) {
                custom.get(n).accept(b);
            }
            ids.put(n, b.save());
        }
    }

    private String id(int n) {
        return Tsid.from(ids.get(n)).toString();
    }

    private ResultActions search(String type, String keyword, String sort) throws Exception {
        return mvc.perform(get("/posts").param("searchType", type).param("keyword", keyword).param("sort", sort));
    }

    private ResultActions next(ResultActions prev) throws Exception {
        String cursor = JsonPath.read(prev.andReturn().getResponse().getContentAsString(), "$.nextCursor");
        return mvc.perform(get("/posts").param("cursor", cursor));
    }

    @Test
    @DisplayName("AC-30: 요청 한 번에 한 구간만 찾는다. 구간을 다 보면 needMoreSearch로 버튼을 띄우고, cursor로 다음 구간 하나를 찾는다")
    void oneRangePerRequest() throws Exception {
        posts(Map.of(20, b -> b.title("자바 20"), 12, b -> b.title("자바 12"),
                11, b -> b.title("자바 11"), 3, b -> b.title("자바 3")));
        ResultActions r1 = search("TITLE", "자바", "LATEST")
                .andExpect(jsonPath("$.items[*].id", contains(id(20))))
                .andExpect(jsonPath("$.needMoreSearch").value(true))
                .andExpect(jsonPath("$.searchedUntil").value(at(16).toString()))
                .andExpect(jsonPath("$.hasNext").value(true));
        ResultActions r2 = next(r1)
                .andExpect(jsonPath("$.items[*].id", contains(id(12), id(11))))
                .andExpect(jsonPath("$.needMoreSearch").value(true))
                .andExpect(jsonPath("$.searchedUntil").value(at(11).toString()));
        ResultActions r3 = next(r2)
                .andExpect(jsonPath("$.items", empty()))
                .andExpect(jsonPath("$.needMoreSearch").value(true))
                .andExpect(jsonPath("$.searchedUntil").value(at(6).toString()));
        next(r3)
                .andExpect(jsonPath("$.items[*].id", contains(id(3))))
                .andExpect(jsonPath("$.searchedUntil").value(at(1).toString()))
                .andExpect(jsonPath("$.needMoreSearch").value(false))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.nextCursor", nullValue()));
    }

    @Test
    @DisplayName("AC-29: 한 구간의 일치 글이 페이지보다 많으면 같은 구간에서 스크롤로 이어 받고, 구간이 끝나면 버튼")
    void scrollWithinRange() throws Exception {
        posts(Map.of(20, b -> b.title("자바"), 19, b -> b.title("자바"), 18, b -> b.title("자바"),
                17, b -> b.title("자바"), 12, b -> b.title("자바")));
        ResultActions first = search("TITLE", "자바", "LATEST")
                .andExpect(jsonPath("$.items[*].id", contains(id(20), id(19), id(18))))
                .andExpect(jsonPath("$.needMoreSearch").value(false))
                .andExpect(jsonPath("$.hasNext").value(true));
        ResultActions second = next(first)
                .andExpect(jsonPath("$.items[*].id", contains(id(17))))
                .andExpect(jsonPath("$.needMoreSearch").value(true));
        next(second).andExpect(jsonPath("$.items[*].id", contains(id(12))));
    }

    @Test
    @DisplayName("AC-30: 한 구간에서 딱 페이지 크기만큼 찾아도, 구간이 끝났으면 다음 구간은 버튼으로만 간다")
    void exactPageEndsRange() throws Exception {
        posts(Map.of(20, b -> b.title("자바"), 19, b -> b.title("자바"), 18, b -> b.title("자바"),
                12, b -> b.title("자바")));
        search("TITLE", "자바", "LATEST")
                .andExpect(jsonPath("$.items[*].id", contains(id(20), id(19), id(18))))
                .andExpect(jsonPath("$.needMoreSearch").value(true))
                .andExpect(jsonPath("$.hasNext").value(true));
    }

    @Test
    @DisplayName("AC-31: 좋아요순은 구간 안에서 정렬하고, 다음 구간의 글은 그 뒤에 나온다")
    void likesWithinRange() throws Exception {
        posts(Map.of(20, b -> b.title("자바").likes(1), 19, b -> b.title("자바").likes(5),
                17, b -> b.title("자바").likes(3), 15, b -> b.title("자바").likes(100)));
        ResultActions first = search("TITLE", "자바", "LIKES")
                .andExpect(jsonPath("$.items[*].id", contains(id(19), id(17), id(20))))
                .andExpect(jsonPath("$.needMoreSearch").value(true));
        next(first).andExpect(jsonPath("$.items[*].id", contains(id(15))));
    }

    @Test
    @DisplayName("AC-28: CONTENT는 내용만, TITLE_CONTENT는 제목이나 내용에서 찾는다")
    void scopes() throws Exception {
        posts(Map.of(20, b -> b.title("스프링 제목"), 19, b -> b.content("본문에 스프링")));
        search("CONTENT", "스프링", "LATEST").andExpect(jsonPath("$.items[*].id", contains(id(19))));
        search("TITLE_CONTENT", "스프링", "LATEST").andExpect(jsonPath("$.items[*].id", contains(id(20), id(19))));
    }

    @Test
    @DisplayName("AC-8·28: 삭제된 글은 구간 행 수에는 들어가지만 결과에서는 빠진다")
    void deletedCountsButHidden() throws Exception {
        posts(Map.of(20, b -> b.title("자바").deleted(), 19, b -> b.title("자바")));
        search("TITLE", "자바", "LATEST").andExpect(jsonPath("$.items[*].id", contains(id(19))));
    }

    @Test
    @DisplayName("검색어의 %, _ 는 글자 그대로 찾는다")
    void likeEscape() throws Exception {
        posts(Map.of(20, b -> b.title("할인 50%"), 19, b -> b.title("500원")));
        search("TITLE", "0%", "LATEST").andExpect(jsonPath("$.items[*].id", contains(id(20))));
        search("TITLE", "5_0", "LATEST").andExpect(jsonPath("$.items", empty()));
    }

    @Test
    @DisplayName("다음 구간이 기간 시작보다 오래됐으면 버튼을 띄우지 않고 hasNext=false")
    void periodStopsRanges() throws Exception {
        posts(Map.of(20, b -> b.title("자바"), 14, b -> b.title("자바")));
        clock.set(at(20).plus(Duration.ofMinutes(52))); // 최근 1시간 = 12번 글 이후. R2(15~11)의 가장 오래된 행(11번)이 기간 밖
        ResultActions first = mvc.perform(get("/posts").param("searchType", "TITLE").param("keyword", "자바")
                        .param("period", "HOUR"))
                .andExpect(jsonPath("$.items[*].id", contains(id(20))))
                .andExpect(jsonPath("$.needMoreSearch").value(true));
        next(first)
                .andExpect(jsonPath("$.items[*].id", contains(id(14))))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.needMoreSearch").value(false));
    }
}
