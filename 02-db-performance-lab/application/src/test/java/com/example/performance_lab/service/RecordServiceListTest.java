package com.example.performance_lab.service;

import com.example.performance_lab.dto.RecordPageResponse;
import com.example.performance_lab.dto.SearchScope;
import com.example.performance_lab.dto.SortOrder;
import com.example.performance_lab.repository.RecordRepository;
import com.example.performance_lab.repository.RecordSummary;
import com.github.f4b6a3.tsid.Tsid;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RecordServiceListTest {

    private RecordRepository repository;
    private RecordService service;

    @BeforeEach
    void setUp() {
        repository = mock(RecordRepository.class);
        service = new RecordService(repository, Clock.systemUTC());
    }

    @Test
    @DisplayName("13건이 오면 12건만 돌려주고, 12번째 글 id를 다음 커서로 준다")
    void hasNextPage() {
        List<RecordSummary> rows = records(13);
        when(repository.findPage(any(), any(), any(), any(), any(), anyInt())).thenReturn(rows);

        RecordPageResponse page = service.listRecords(null, null, null, SortOrder.LATEST, null);

        assertThat(page.items()).hasSize(12);
        assertThat(page.nextCursor()).isEqualTo(Tsid.from(rows.get(11).id()).toString());
    }

    @Test
    @DisplayName("12건 이하가 오면 마지막 묶음이라 다음 커서가 없다")
    void lastPage() {
        when(repository.findPage(any(), any(), any(), any(), any(), anyInt())).thenReturn(records(5));

        RecordPageResponse page = service.listRecords(null, null, null, SortOrder.LATEST, null);

        assertThat(page.items()).hasSize(5);
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    @DisplayName("결과가 0건이면 빈 목록과 null 커서를 준다")
    void emptyPage() {
        when(repository.findPage(any(), any(), any(), any(), any(), anyInt())).thenReturn(List.of());

        RecordPageResponse page = service.listRecords("인터뷰", SearchScope.TITLE, "블랙웰울트라", SortOrder.LATEST, null);

        assertThat(page.items()).isEmpty();
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    @DisplayName("리포지토리에는 다음 묶음 확인용으로 13건을 요청한다")
    void requestsPageSizePlusOne() {
        when(repository.findPage(any(), any(), any(), any(), any(), anyInt())).thenReturn(List.of());

        service.listRecords(null, null, null, SortOrder.LATEST, null);

        verify(repository).findPage(isNull(), eq(SearchScope.TITLE), isNull(), eq(SortOrder.LATEST), isNull(), eq(13));
    }

    @Test
    @DisplayName("빈 카테고리·검색어는 조건 없음(null)으로, 검색어 앞뒤 공백은 잘라서 넘긴다")
    void normalizesBlankAndTrim() {
        when(repository.findPage(any(), any(), any(), any(), any(), anyInt())).thenReturn(List.of());

        service.listRecords("  ", SearchScope.CONTENT, "  CUDA  ", SortOrder.OLDEST, "");

        verify(repository).findPage(isNull(), eq(SearchScope.CONTENT), eq("CUDA"), eq(SortOrder.OLDEST), isNull(), eq(13));
    }

    @Test
    @DisplayName("커서 문자열(TSID)을 long id로 바꿔 넘긴다")
    void decodesCursor() {
        long id = Tsid.fast().toLong();
        when(repository.findPage(any(), any(), any(), any(), any(), anyInt())).thenReturn(List.of());

        service.listRecords("AI", SearchScope.TITLE_CONTENT, "엔비디아", SortOrder.LATEST, Tsid.from(id).toString());

        verify(repository).findPage(eq("AI"), eq(SearchScope.TITLE_CONTENT), eq("엔비디아"), eq(SortOrder.LATEST), eq(id), eq(13));
    }

    @Test
    @DisplayName("정렬이 null이면 최신순으로 조회한다")
    void defaultsSortToLatest() {
        when(repository.findPage(any(), any(), any(), any(), any(), anyInt())).thenReturn(List.of());

        service.listRecords(null, null, null, null, null);

        verify(repository).findPage(isNull(), eq(SearchScope.TITLE), isNull(), eq(SortOrder.LATEST), isNull(), eq(13));
    }

    @Test
    @DisplayName("검색어가 1자면 예외를 던지고 DB를 조회하지 않는다")
    void rejectsOneCharKeyword() {
        assertThatThrownBy(() -> service.listRecords(null, SearchScope.TITLE, "칩", SortOrder.LATEST, null))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(repository);
    }

    /** id가 큰 것부터(최신순) n건 */
    private static List<RecordSummary> records(int n) {
        long base = Tsid.fast().toLong();
        return LongStream.range(0, n)
                .mapToObj(i -> new RecordSummary(base - i, "제목" + i, "AI", "요약" + i, Instant.now()))
                .toList();
    }
}
