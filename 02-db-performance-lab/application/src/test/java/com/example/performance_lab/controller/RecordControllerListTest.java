package com.example.performance_lab.controller;

import com.example.performance_lab.exception.GlobalExceptionHandler;
import com.example.performance_lab.repository.RecordRepository;
import com.example.performance_lab.service.RecordService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 목록 API의 잘못된 입력이 500이 아니라 400으로 나가는지 확인한다. DB는 쓰지 않는다. */
class RecordControllerListTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        RecordRepository repository = mock(RecordRepository.class);
        when(repository.findPage(any(), any(), any(), any(), any(), anyInt())).thenReturn(List.of());
        RecordService service = new RecordService(repository, Clock.systemUTC());
        mockMvc = MockMvcBuilders.standaloneSetup(new RecordController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("잘못된 입력은 400과 오류 본문을 준다")
    @ValueSource(strings = {
            "/records?q=A",              // 1자 검색어
            "/records?cursor=not-a-tsid", // TSID가 아닌 커서
            "/records?sort=BAD",          // 없는 정렬
            "/records?scope=BAD&q=CUDA"   // 없는 검색 범위
    })
    void badRequest(String url) throws Exception {
        mockMvc.perform(get(url))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("올바른 입력은 200을 준다")
    @ValueSource(strings = {"/records", "/records?category=AI&q=CUDA&scope=CONTENT&sort=OLDEST"})
    void ok(String url) throws Exception {
        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray());
    }
}
