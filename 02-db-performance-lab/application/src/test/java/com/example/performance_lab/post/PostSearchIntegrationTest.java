package com.example.performance_lab.post;

import com.example.performance_lab.support.IntegrationTest;
import com.github.f4b6a3.tsid.Tsid;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;


import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/** T10: 작성자·태그 검색 (AC-26, AC-27, AC-32). 파라미터 검증은 ControllerValidationTest */
class PostSearchIntegrationTest extends IntegrationTest {

    private long swyang;
    private long other;

    @BeforeEach
    void members() {
        swyang = fx.member("swyang");
        other = fx.member("swyang2");
    }

    private static String id(long v) {
        return Tsid.from(v).toString();
    }

    @Test
    @DisplayName("AC-26: 작성자 이름이 정확히 같은 글만 찾는다. 일부만 같으면 찾지 않는다")
    void authorExact() throws Exception {
        long mine = fx.post(swyang, NOW.minusSeconds(10)).save();
        fx.post(other, NOW.minusSeconds(5)).save();
        mvc.perform(get("/posts").param("searchType", "AUTHOR").param("keyword", "swyang"))
                .andExpect(jsonPath("$.items[*].id", contains(id(mine))))
                .andExpect(jsonPath("$.needMoreSearch").value(false))
                .andExpect(jsonPath("$.searchedUntil", nullValue()));
        mvc.perform(get("/posts").param("searchType", "AUTHOR").param("keyword", "swy"))
                .andExpect(jsonPath("$.items", empty()));
    }

    @Test
    @DisplayName("AC-27: 태그 검색어를 소문자로 바꾸고 양옆 공백을 지워 정확히 같은 태그만 찾는다")
    void tagNormalized() throws Exception {
        long java = fx.post(swyang, NOW.minusSeconds(10)).tags("java", "spring").save();
        fx.post(swyang, NOW.minusSeconds(5)).tags("javascript").save();
        mvc.perform(get("/posts").param("searchType", "TAG").param("keyword", " JaVa "))
                .andExpect(jsonPath("$.items[*].id", contains(id(java))))
                .andExpect(jsonPath("$.needMoreSearch").value(false))
                .andExpect(jsonPath("$.searchedUntil", nullValue()));
    }

    @Test
    @DisplayName("AC-26·27: 작성자·태그 검색에도 좋아요순, 기간, 삭제 제외가 적용된다")
    void filtersApply() throws Exception {
        long low = fx.post(swyang, NOW.minusSeconds(30)).likes(1).tags("db").save();
        long high = fx.post(swyang, NOW.minusSeconds(20)).likes(9).tags("db").save();
        fx.post(swyang, NOW.minusSeconds(10)).likes(99).tags("db").deleted().save();
        fx.post(swyang, NOW.minusSeconds(7200)).likes(50).tags("db").save();
        mvc.perform(get("/posts").param("searchType", "TAG").param("keyword", "db")
                        .param("sort", "LIKES").param("period", "HOUR"))
                .andExpect(jsonPath("$.items[*].id", contains(id(high), id(low))));
        mvc.perform(get("/posts").param("searchType", "AUTHOR").param("keyword", "swyang")
                        .param("sort", "LIKES").param("period", "HOUR"))
                .andExpect(jsonPath("$.items[*].id", contains(id(high), id(low))));
    }

}
