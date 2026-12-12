package com.example.performance_lab.controller;

import com.example.performance_lab.auth.MemberResolver;
import com.example.performance_lab.service.ImageService;
import com.example.performance_lab.service.LikeService;
import com.example.performance_lab.service.PostCommandService;
import com.example.performance_lab.service.PostDetailService;
import com.example.performance_lab.service.PostQueryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 컨트롤러 입력 검증 (AC-3, AC-5, AC-11, AC-33, AC-34, AC-39, AC-40, AC-41 일부).
 * 잘못된 입력은 400 {code: BAD_REQUEST}이고 서비스까지 가지 않는다. DB 없이 돈다.
 */
@WebMvcTest(controllers = {PostController.class, ImageController.class})
class ControllerValidationTest {

    @Autowired MockMvc mvc;
    @MockitoBean PostQueryService queryService;
    @MockitoBean PostCommandService commandService;
    @MockitoBean PostDetailService detailService;
    @MockitoBean LikeService likeService;
    @MockitoBean ImageService imageService;
    @MockitoBean MemberResolver memberResolver;

    @BeforeEach
    void member() {
        when(memberResolver.require(any())).thenReturn(1L);
    }

    // ---- 글 작성·수정 본문 ----

    static String json(String title, String content, String tags, String keys, String thumb) {
        return "{\"title\":" + title + ",\"content\":" + content + ",\"tags\":" + tags
                + ",\"imageKeys\":" + keys + ",\"thumbnailKey\":" + thumb + "}";
    }

    static String q(String s) {
        return "\"" + s + "\"";
    }

    static String list(int n, String prefix, int length) {
        return IntStream.range(0, n).mapToObj(i -> q((prefix + i + "x".repeat(length)).substring(0, length)))
                .collect(Collectors.joining(",", "[", "]"));
    }

    static Stream<Arguments> invalidBodies() {
        return Stream.of(
                Arguments.of("제목 없음", json("null", q("c"), "[]", "[]", "null")),
                Arguments.of("제목 공백", json(q("  "), q("c"), "[]", "[]", "null")),
                Arguments.of("제목 201자", json(q("a".repeat(201)), q("c"), "[]", "[]", "null")),
                Arguments.of("내용 공백", json(q("t"), q(" "), "[]", "[]", "null")),
                Arguments.of("내용 50,001자", json(q("t"), q("가".repeat(50_001)), "[]", "[]", "null")),
                Arguments.of("태그 6개 (AC-3)", json(q("t"), q("c"), list(6, "t", 3), "[]", "null")),
                Arguments.of("태그 51자 (AC-40)", json(q("t"), q("c"), list(1, "t", 51), "[]", "null")),
                Arguments.of("빈 태그 (AC-40)", json(q("t"), q("c"), "[\" \"]", "[]", "null")),
                Arguments.of("null 태그", json(q("t"), q("c"), "[null]", "[]", "null")),
                Arguments.of("사진 11장 (AC-5)", json(q("t"), q("c"), "[]", list(11, "k", 5), "null")),
                Arguments.of("null 사진 키", json(q("t"), q("c"), "[]", "[null]", "null")),
                Arguments.of("빈 사진 키", json(q("t"), q("c"), "[]", "[\"\"]", "null")),
                Arguments.of("썸네일이 사진 목록에 없음 (AC-41)", json(q("t"), q("c"), "[]", "[\"k1\"]", q("k2"))),
                Arguments.of("사진 없이 썸네일만 (AC-41)", json(q("t"), q("c"), "[]", "[]", q("k1"))),
                Arguments.of("깨진 JSON", "{\"title\": "),
                Arguments.of("빈 본문", ""),
                Arguments.of("타입이 다른 필드", "{\"title\":\"t\",\"content\":\"c\",\"tags\":\"java\"}"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidBodies")
    @DisplayName("글 작성: 잘못된 본문은 400이고 서비스를 부르지 않는다")
    void createRejects(String name, String body) throws Exception {
        mvc.perform(post("/posts").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
        verifyNoInteractions(commandService);
    }

    @Test
    @DisplayName("글 수정에도 같은 검증이 적용된다")
    void updateRejects() throws Exception {
        mvc.perform(put("/posts/0K3QYH1N6A8ZP").contentType(MediaType.APPLICATION_JSON)
                        .content(json(q(" "), q("c"), "[]", "[]", "null")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(commandService);
    }

    @Test
    @DisplayName("경계값은 통과한다: 제목 200자, 내용 50,000자, 태그 50자 5개, 사진 10장")
    void createBoundaries() throws Exception {
        String body = json(q("a".repeat(200)), q("가".repeat(50_000)), list(5, "t", 50), list(10, "k", 5), "null");
        mvc.perform(post("/posts").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        verify(commandService).create(anyLong(), any());
    }

    // ---- 목록·검색 파라미터 ----

    private static MockHttpServletRequestBuilder list(String query) {
        MockHttpServletRequestBuilder req = get("/posts");
        for (String pair : query.split("&")) {
            String[] kv = pair.split("=", 2);
            req.param(kv[0], kv[1]);
        }
        return req;
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "searchType만 있음 (AC-33)            | searchType=TITLE",
            "keyword만 있음 (AC-33)               | keyword=java",
            "공백 keyword (AC-33)                 | searchType=TAG&keyword=  ",
            "제목 검색어 1자 (AC-39)               | searchType=TITLE&keyword= a ",
            "내용 검색어 1자 (AC-39)               | searchType=CONTENT&keyword=a",
            "cursor와 다른 파라미터 함께 (AC-34)     | cursor=abc&sort=LIKES",
            "없는 정렬값                           | sort=OLDEST",
            "없는 기간값                           | period=MONTH",
    })
    @DisplayName("목록: 잘못된 파라미터는 400이고 서비스를 부르지 않는다")
    void listRejects(String name, String query) throws Exception {
        mvc.perform(list(query)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
        verifyNoInteractions(queryService);
    }

    @Test
    @DisplayName("목록: 검색어는 100자까지, 101자면 400")
    void keywordMaxLength() throws Exception {
        mvc.perform(list("searchType=TITLE&keyword=" + "a".repeat(100))).andExpect(status().isOk());
        mvc.perform(list("searchType=TITLE&keyword=" + "a".repeat(101))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "제목 검색어 2자 (AC-39)  | searchType=TITLE&keyword=ab",
            "작성자 1자 (AC-39)       | searchType=AUTHOR&keyword=a",
            "태그 1자 (AC-39)         | searchType=TAG&keyword=c",
            "cursor만                 | cursor=abc",
    })
    @DisplayName("목록: 허용되는 조합은 200")
    void listAccepts(String name, String query) throws Exception {
        mvc.perform(list(query)).andExpect(status().isOk());
    }

    // ---- 업로드 URL ----

    @ParameterizedTest(name = "[{0}] [{1}]")
    @CsvSource(value = {"image/bmp, 100", "IMAGE/PNG, 100", "NULL, 100",
            "image/png, 0", "image/png, 15728641", "image/png, NULL"}, nullValues = "NULL")
    @DisplayName("업로드 URL: 허용하지 않는 형식, 0바이트, 15MB 초과는 400 (AC-11)")
    void uploadRejects(String type, Long size) throws Exception {
        String body = "{\"contentType\":" + (type == null ? "null" : q(type)) + ",\"size\":" + size + "}";
        mvc.perform(post("/images/upload-url").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
        verifyNoInteractions(imageService);
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"image/jpeg, 1", "image/webp, 15728640"})
    @DisplayName("업로드 URL: 1바이트와 15MB 정각은 허용 (AC-11)")
    void uploadBoundaries(String type, long size) throws Exception {
        mvc.perform(post("/images/upload-url").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contentType\":" + q(type) + ",\"size\":" + size + "}"))
                .andExpect(status().isOk());
    }
}
