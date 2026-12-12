package com.example.performance_lab.service;

import com.example.performance_lab.dto.LikeResponse;
import com.example.performance_lab.exception.NotFoundException;
import com.example.performance_lab.repository.LikeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 좋아요·취소. 이미 그 상태면 오류 없이 현재 상태를 돌려준다 */
@Service
@RequiredArgsConstructor
public class LikeService {

    private final LikeRepository likes;

    @Transactional
    public LikeResponse like(long memberId, long postId) {
        checkPost(postId);
        if (likes.add(postId, memberId)) {
            likes.changeCount(postId, 1);
        }
        return new LikeResponse(true, likes.count(postId));
    }

    @Transactional
    public LikeResponse unlike(long memberId, long postId) {
        checkPost(postId);
        if (likes.remove(postId, memberId)) {
            likes.changeCount(postId, -1);
        }
        return new LikeResponse(false, likes.count(postId));
    }

    private void checkPost(long postId) {
        if (!likes.postExists(postId)) {
            throw new NotFoundException("글을 찾을 수 없습니다.");
        }
    }
}
