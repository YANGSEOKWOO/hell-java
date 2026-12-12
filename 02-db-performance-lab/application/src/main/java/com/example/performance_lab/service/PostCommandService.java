package com.example.performance_lab.service;

import com.example.performance_lab.dto.PostWriteRequest;
import com.example.performance_lab.exception.ForbiddenException;
import com.example.performance_lab.exception.NotFoundException;
import com.example.performance_lab.repository.ImageRepository;
import com.example.performance_lab.repository.PostCommandRepository;
import com.example.performance_lab.storage.ImageStorage;
import com.github.f4b6a3.tsid.TsidCreator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 글 작성·수정·삭제. 형식·길이는 컨트롤러가 검증하고, 여기서는 DB가 필요한 규칙(권한, 사진 소유·존재)을 본다.
 * 규칙에 어긋나면 아무것도 바꾸지 않는다 (트랜잭션 하나).
 */
@Service
@RequiredArgsConstructor
public class PostCommandService {

    private final PostCommandRepository posts;
    private final ImageRepository images;
    private final ImageStorage storage;
    private final Clock clock;

    @Transactional
    public long create(long memberId, PostWriteRequest req) {
        Valid v = normalize(req);
        checkImages(memberId, null, v.imageKeys());
        long id = TsidCreator.getTsid().toLong();
        posts.insert(id, memberId, v.title(), v.content(), v.thumbnailKey(), clock.instant());
        posts.replaceTags(id, v.tags());
        activate(id, v.imageKeys());
        return id;
    }

    /** 글 전체를 새 내용으로 바꾼다. 빠진 사진은 DELETED로 두고 정리 배치가 지운다 */
    @Transactional
    public void update(long memberId, long postId, PostWriteRequest req) {
        checkOwner(memberId, postId);
        Valid v = normalize(req);
        checkImages(memberId, postId, v.imageKeys());
        posts.update(postId, v.title(), v.content(), v.thumbnailKey(), clock.instant());
        posts.replaceTags(postId, v.tags());
        images.markDeletedExcept(postId, v.imageKeys());
        activate(postId, v.imageKeys());
    }

    /** 소프트 삭제. 복구는 없다 */
    @Transactional
    public void delete(long memberId, long postId) {
        checkOwner(memberId, postId);
        posts.softDelete(postId, clock.instant());
        images.markAllDeleted(postId);
    }

    /** 검사와 연결 사이에 다른 요청(같은 키의 글 저장, 정리 배치)이 끼어들면 행 수가 모자라다: 400으로 롤백 */
    private void activate(long postId, List<String> keys) {
        if (images.activate(postId, keys) != keys.size()) {
            throw new IllegalArgumentException("다른 요청이 사용 중인 사진이 있습니다. 다시 시도해 주세요.");
        }
    }

    private void checkOwner(long memberId, long postId) {
        long owner = posts.findOwner(postId).orElseThrow(() -> new NotFoundException("글을 찾을 수 없습니다."));
        if (owner != memberId) {
            throw new ForbiddenException();
        }
    }

    /**
     * 쓸 수 있는 사진: 본인이 발급받았고, 저장소에 파일이 있고, 아직 글에 안 붙었거나(PENDING) 이 글의 사진(ACTIVE)이다.
     * 하나라도 어긋나면 400. 이 검사는 무엇을 바꾸기 전에 한다.
     */
    private void checkImages(long memberId, Long postId, List<String> keys) {
        Map<String, ImageRepository.ImageRow> rows = new HashMap<>();
        images.findByKeys(keys).forEach(r -> rows.put(r.fileKey(), r));
        for (String key : keys) {
            ImageRepository.ImageRow r = rows.get(key);
            boolean usable = r != null && r.memberId() == memberId
                    && ("PENDING".equals(r.status())
                    || ("ACTIVE".equals(r.status()) && postId != null && postId.equals(r.postId())));
            if (!usable || !storage.exists(key)) {
                throw new IllegalArgumentException("쓸 수 없는 사진 키입니다: " + key);
            }
        }
    }

    record Valid(String title, String content, Set<String> tags, List<String> imageKeys, String thumbnailKey) {
    }

    /** 저장할 모양으로 바꾼다: 제목 양옆 공백, 태그 소문자·중복 제거, 사진 키 중복 제거, 기본 썸네일(첫 사진) */
    static Valid normalize(PostWriteRequest req) {
        List<String> keys = req.imageKeys() == null ? List.of() : List.copyOf(new LinkedHashSet<>(req.imageKeys()));
        String thumbnail = req.thumbnailKey() != null ? req.thumbnailKey() : keys.isEmpty() ? null : keys.getFirst();
        return new Valid(req.title().strip(), req.content(), normalizeTags(req.tags()), keys, thumbnail);
    }

    static Set<String> normalizeTags(List<String> raw) {
        Set<String> tags = new LinkedHashSet<>();
        for (String t : raw == null ? List.<String>of() : raw) {
            tags.add(t.strip().toLowerCase(Locale.ROOT));
        }
        return tags;
    }
}
