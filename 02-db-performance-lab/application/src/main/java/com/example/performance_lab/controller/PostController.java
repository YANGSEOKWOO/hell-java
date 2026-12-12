package com.example.performance_lab.controller;

import com.example.performance_lab.auth.MemberResolver;
import com.example.performance_lab.dto.IdResponse;
import com.example.performance_lab.dto.Period;
import com.example.performance_lab.dto.LikeResponse;
import com.example.performance_lab.dto.PostDetailResponse;
import com.example.performance_lab.service.LikeService;
import com.example.performance_lab.dto.PostWriteRequest;
import com.example.performance_lab.service.PostDetailService;
import com.example.performance_lab.service.PostCommandService;
import com.github.f4b6a3.tsid.Tsid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import com.example.performance_lab.dto.PostPageResponse;
import com.example.performance_lab.dto.PostSort;
import com.example.performance_lab.dto.SearchType;
import com.example.performance_lab.service.PostQueryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/posts")
@RequiredArgsConstructor
public class PostController {

    private final PostQueryService queryService;
    private final PostCommandService commandService;
    private final PostDetailService detailService;
    private final LikeService likeService;
    private final MemberResolver memberResolver;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public IdResponse create(@RequestHeader(value = MemberResolver.HEADER, required = false) String member,
                             @Valid @RequestBody PostWriteRequest request) {
        long memberId = memberResolver.require(member);
        return new IdResponse(Tsid.from(commandService.create(memberId, request)).toString());
    }

    @GetMapping("/{id}")
    public PostDetailResponse detail(@RequestHeader(value = MemberResolver.HEADER, required = false) String member,
                                     @PathVariable String id) {
        return detailService.read(PostIds.parse(id), memberResolver.resolve(member));
    }

    @PostMapping("/{id}/likes")
    public LikeResponse like(@RequestHeader(value = MemberResolver.HEADER, required = false) String member,
                             @PathVariable String id) {
        long memberId = memberResolver.require(member);
        return likeService.like(memberId, PostIds.parse(id));
    }

    @DeleteMapping("/{id}/likes")
    public LikeResponse unlike(@RequestHeader(value = MemberResolver.HEADER, required = false) String member,
                               @PathVariable String id) {
        long memberId = memberResolver.require(member);
        return likeService.unlike(memberId, PostIds.parse(id));
    }

    @PutMapping("/{id}")
    public IdResponse update(@RequestHeader(value = MemberResolver.HEADER, required = false) String member,
                             @PathVariable String id, @Valid @RequestBody PostWriteRequest request) {
        long memberId = memberResolver.require(member);
        commandService.update(memberId, PostIds.parse(id), request);
        return new IdResponse(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestHeader(value = MemberResolver.HEADER, required = false) String member,
                       @PathVariable String id) {
        long memberId = memberResolver.require(member);
        commandService.delete(memberId, PostIds.parse(id));
    }

    @GetMapping
    public PostPageResponse list(@RequestParam(required = false) SearchType searchType,
                                 @RequestParam(required = false)
                                 @Size(max = 100, message = "검색어는 100자 이하여야 합니다.") String keyword,
                                 @RequestParam(required = false) Period period,
                                 @RequestParam(required = false) PostSort sort,
                                 @RequestParam(required = false) String cursor) {
        validateListParams(searchType, keyword, period, sort, cursor);
        if (cursor != null) {
            return queryService.nextPage(cursor);
        }
        return queryService.firstPage(searchType, keyword,
                period == null ? Period.ALL : period, sort == null ? PostSort.LATEST : sort);
    }

    /**
     * 목록 파라미터 사이의 규칙.
     * - 다음 페이지는 cursor만 받는다 (조건은 cursor 안에 있다)
     * - searchType과 keyword는 함께 오거나 함께 빠진다
     * - 제목·내용 검색어는 2자 이상
     */
    private static void validateListParams(SearchType searchType, String keyword, Period period, PostSort sort,
                                           String cursor) {
        if (cursor != null) {
            if (searchType != null || keyword != null || period != null || sort != null) {
                throw new IllegalArgumentException("cursor와 다른 조건은 함께 보낼 수 없습니다.");
            }
            return;
        }
        boolean hasKeyword = keyword != null && !keyword.isBlank();
        if ((searchType == null) == hasKeyword) {
            throw new IllegalArgumentException("searchType과 keyword는 함께 보내야 합니다.");
        }
        if (searchType != null && searchType.isRangeSearch() && keyword.strip().length() < 2) {
            throw new IllegalArgumentException("제목·내용 검색어는 2자 이상이어야 합니다.");
        }
    }
}
