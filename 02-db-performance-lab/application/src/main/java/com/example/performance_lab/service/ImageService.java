package com.example.performance_lab.service;

import com.example.performance_lab.dto.UploadUrlRequest;
import com.example.performance_lab.dto.UploadUrlResponse;
import com.example.performance_lab.repository.ImageRepository;
import com.example.performance_lab.storage.ImageStorage;
import com.github.f4b6a3.tsid.TsidCreator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.Map;

/** 업로드 URL 발급. 파일은 클라이언트가 저장소에 직접 올리고, 서버는 키와 상태만 기록한다 */
@Service
@RequiredArgsConstructor
public class ImageService {

    private static final Map<String, String> EXTENSIONS = Map.of(
            "image/jpeg", "jpg", "image/png", "png", "image/gif", "gif", "image/webp", "webp");

    private final ImageRepository images;
    private final ImageStorage storage;
    private final Clock clock;

    public UploadUrlResponse issue(long memberId, UploadUrlRequest req) {
        String ext = EXTENSIONS.get(req.contentType()); // 형식·크기는 컨트롤러에서 검증했다
        String key = "images/" + TsidCreator.getTsid() + "." + ext;
        images.insertPending(key, memberId, clock.instant());
        return new UploadUrlResponse(key, storage.uploadUrl(key, req.contentType()));
    }
}
