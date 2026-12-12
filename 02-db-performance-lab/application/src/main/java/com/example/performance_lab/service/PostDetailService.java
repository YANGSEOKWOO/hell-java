package com.example.performance_lab.service;

import com.example.performance_lab.dto.PostDetailResponse;
import com.example.performance_lab.exception.NotFoundException;
import com.example.performance_lab.repository.ImageRepository;
import com.example.performance_lab.repository.PostDetailRepository;
import com.example.performance_lab.repository.PostDetailRepository.PostDetailRow;
import com.example.performance_lab.storage.ImageStorage;
import com.github.f4b6a3.tsid.Tsid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

/** 글 상세. 회원 조회는 KST 날짜당 한 번만 조회수에 넣는다 */
@Service
@RequiredArgsConstructor
public class PostDetailService {

    /** 조회수 하루의 기준. 서버 기본 시간대(대개 UTC)와 상관없이 한국 날짜로 센다 */
    static final ZoneId VIEW_ZONE = ZoneId.of("Asia/Seoul");

    private final PostDetailRepository posts;
    private final ImageRepository images;
    private final ImageStorage storage;
    private final Clock clock;

    @Transactional
    public PostDetailResponse read(long postId, Long memberId) {
        PostDetailRow post = posts.find(postId).orElseThrow(() -> new NotFoundException("글을 찾을 수 없습니다."));
        int viewCount = post.viewCount();
        if (memberId != null) {
            LocalDate today = LocalDate.ofInstant(clock.instant(), VIEW_ZONE);
            if (posts.recordView(postId, memberId, today)) {
                posts.incrementViewCount(postId);
                viewCount++;
            }
        }
        return new PostDetailResponse(Tsid.from(post.id()).toString(), post.title(), post.content(), post.author(),
                posts.findTags(postId),
                images.findActiveKeys(postId).stream().map(storage::urlOf).toList(),
                storage.urlOf(post.thumbnailKey()), post.likeCount(), viewCount,
                post.createdAt(), post.updatedAt());
    }
}
