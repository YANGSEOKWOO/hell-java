package com.example.performance_lab.service;

import com.example.performance_lab.config.BlogProperties;
import com.example.performance_lab.cursor.Cursor;
import com.example.performance_lab.cursor.CursorCodec;
import com.example.performance_lab.dto.Period;
import com.example.performance_lab.dto.PostPageResponse;
import com.example.performance_lab.dto.PostSort;
import com.example.performance_lab.dto.PostSummaryResponse;
import com.example.performance_lab.dto.SearchType;
import com.example.performance_lab.repository.PostListQuery;
import com.example.performance_lab.repository.PostQueryRepository;
import com.example.performance_lab.repository.PostRow;
import com.example.performance_lab.repository.RangeBounds;
import com.example.performance_lab.storage.ImageStorage;
import com.example.performance_lab.support.time.TsidTime;
import com.github.f4b6a3.tsid.Tsid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * GET /posts: 첫 화면 목록과 검색.
 * 첫 화면·작성자·태그는 인덱스 쿼리 한 번, 제목·내용은 최신 글부터 구간(행 개수)을 나눠 LIKE로 찾는다.
 */
@Service
@RequiredArgsConstructor
public class PostQueryService {

    private final PostQueryRepository repository;
    private final CursorCodec codec;
    private final ImageStorage storage;
    private final BlogProperties props;
    private final Clock clock;

    /** 첫 요청. 조건과 id 상한(지금 이후에 쓴 글 제외)을 고정하고 첫 페이지를 준다. */
    public PostPageResponse firstPage(SearchType type, String keyword, Period period, PostSort sort) {
        return start(type, normalizeKeyword(type, keyword), period, sort, false);
    }

    /** 다음 페이지. 변조된 Cursor는 첫 화면, 만료된 Cursor는 같은 조건의 첫 페이지를 reset=true로 준다. */
    public PostPageResponse nextPage(String token) {
        CursorCodec.Decoded d = codec.decode(token, clock.instant());
        return switch (d.status()) {
            case VALID -> page(d.cursor(), false);
            case EXPIRED -> {
                Cursor c = d.cursor();
                yield start(c.searchType(), c.keyword(), c.period(), c.sort(), true);
            }
            case TAMPERED -> start(null, null, Period.ALL, PostSort.LATEST, true);
        };
    }

    private PostPageResponse start(SearchType type, String keyword, Period period, PostSort sort, boolean reset) {
        Instant now = clock.instant();
        Cursor c = new Cursor(type, keyword, sort, period, period.startFrom(now),
                null, null, null, TsidTime.minIdAt(now.plusMillis(1)), null);
        return page(c, reset);
    }

    private PostPageResponse page(Cursor c, boolean reset) {
        return c.searchType() != null && c.searchType().isRangeSearch()
                ? rangePage(c, reset)
                : indexPage(c, reset);
    }

    /** 첫 화면, 작성자·태그 검색: 12+1개를 읽어 13번째가 있으면 다음 페이지가 있다고 본다 */
    private PostPageResponse indexPage(Cursor c, boolean reset) {
        int size = props.pageSize();
        List<PostRow> rows = repository.findPage(new PostListQuery(c.searchType(), c.keyword(), c.sort(),
                c.periodStart(), c.lastId(), c.lastLikeCount(), c.untilId(), size + 1));
        boolean hasNext = rows.size() > size;
        List<PostRow> items = hasNext ? rows.subList(0, size) : rows;
        String next = hasNext ? encodeAfter(c, items.getLast(), null) : null;
        return response(items, next, hasNext, false, null, reset);
    }

    /**
     * 제목·내용 검색. 구간을 하나씩 내려가며 일치 글을 모은다.
     * - 한 구간에서 페이지를 넘치게 채우면, 같은 구간 안의 마지막 글 위치를 Cursor에 담는다.
     * - 구간을 다 쓰면 다음 구간으로 넘어간다. 요청당 maxRanges 구간까지만 본다.
     * - 그래도 못 채웠고 더 이전 글이 있으면 needMoreSearch=true.
     */
    private PostPageResponse rangePage(Cursor c, boolean reset) {
        int size = props.pageSize();
        int rangeSize = props.search().rangeSize();
        long upper = c.rangeUpperId() != null ? c.rangeUpperId() : c.untilId();
        Long lastId = c.lastId();
        Integer lastLike = c.lastLikeCount();

        List<PostRow> collected = new ArrayList<>();
        Instant searchedUntil = null;
        boolean moreRows = true;

        for (int scanned = 0; scanned < props.search().maxRanges(); scanned++) {
            RangeBounds range = repository.rangeBounds(upper, rangeSize);
            if (range.rowCount() == 0) {
                moreRows = false;
                break;
            }
            searchedUntil = range.lowCreatedAt();
            List<PostRow> matches = repository.findRangeMatches(c.searchType(), c.keyword(), c.sort(),
                    c.periodStart(), range.lowId(), upper);
            if (lastId != null) {
                matches = after(matches, c.sort(), lastId, lastLike);
                lastId = null;
                lastLike = null;
            }
            int need = size + 1 - collected.size();
            collected.addAll(matches.subList(0, Math.min(need, matches.size())));

            if (collected.size() > size) { // 이 구간에 글이 더 남았다: 같은 구간 안에서 이어 받는다
                List<PostRow> items = collected.subList(0, size);
                return response(items, encodeAfter(c, items.getLast(), upper), true, false, searchedUntil, reset);
            }

            moreRows = range.rowCount() == rangeSize && repository.existsBelow(range.lowId())
                    && (c.periodStart() == null || !range.lowCreatedAt().isBefore(c.periodStart()));
            upper = range.lowId();
            if (!moreRows || collected.size() == size) {
                break;
            }
        }

        String next = moreRows ? encodeRangeStart(c, upper) : null;
        boolean needMore = moreRows && collected.size() < size;
        return response(collected, next, moreRows, needMore, searchedUntil, reset);
    }

    /** 이미 준 위치 다음의 글만 남긴다. 정렬 순서는 SQL에서 맞춰 왔다 */
    private static List<PostRow> after(List<PostRow> rows, PostSort sort, long lastId, Integer lastLike) {
        return rows.stream().filter(r -> sort == PostSort.LIKES
                ? r.likeCount() < lastLike || (r.likeCount() == lastLike && r.id() < lastId)
                : r.id() < lastId).toList();
    }

    private String encodeAfter(Cursor c, PostRow last, Long rangeUpper) {
        return codec.encode(new Cursor(c.searchType(), c.keyword(), c.sort(), c.period(), c.periodStart(),
                last.id(), last.likeCount(), rangeUpper, c.untilId(), expiry()));
    }

    private String encodeRangeStart(Cursor c, long rangeUpper) {
        return codec.encode(new Cursor(c.searchType(), c.keyword(), c.sort(), c.period(), c.periodStart(),
                null, null, rangeUpper, c.untilId(), expiry()));
    }

    /** 페이지를 줄 때마다 만료 시각을 지금부터 다시 센다 */
    private Instant expiry() {
        return clock.instant().plus(props.cursor().ttl());
    }

    private PostPageResponse response(List<PostRow> items, String next, boolean hasNext, boolean needMore,
                                      Instant searchedUntil, boolean reset) {
        return new PostPageResponse(items.stream().map(this::toResponse).toList(), next, hasNext,
                needMore, searchedUntil, reset);
    }

    private PostSummaryResponse toResponse(PostRow r) {
        return new PostSummaryResponse(Tsid.from(r.id()).toString(), r.title(), r.author(),
                storage.urlOf(r.thumbnailKey()), r.likeCount(), r.viewCount(), r.createdAt());
    }

    /** 형식은 컨트롤러에서 검증했다. 양옆 공백을 지우고 태그는 소문자로 */
    static String normalizeKeyword(SearchType type, String keyword) {
        if (type == null) {
            return null;
        }
        String kw = keyword.strip();
        return type == SearchType.TAG ? kw.toLowerCase(Locale.ROOT) : kw;
    }
}
