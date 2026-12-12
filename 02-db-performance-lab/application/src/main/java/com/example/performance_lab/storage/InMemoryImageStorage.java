package com.example.performance_lab.storage;

import com.example.performance_lab.config.BlogProperties;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 메모리 가짜 저장소. 테스트에서 업로드 완료(put)와 삭제 실패(failDeleteOf)를 흉내 낸다. */
@Component
public class InMemoryImageStorage implements ImageStorage {

    private final String baseUrl;
    private final Set<String> files = ConcurrentHashMap.newKeySet();
    private final Set<String> failingDeletes = ConcurrentHashMap.newKeySet();

    public InMemoryImageStorage(BlogProperties props) {
        this.baseUrl = props.image().baseUrl();
    }

    @Override
    public String uploadUrl(String fileKey, String contentType) {
        return baseUrl + "upload/" + fileKey + "?signature=fake";
    }

    @Override
    public boolean exists(String fileKey) {
        return files.contains(fileKey);
    }

    @Override
    public void delete(String fileKey) {
        if (failingDeletes.contains(fileKey)) {
            throw new IllegalStateException("저장소 삭제 실패: " + fileKey);
        }
        files.remove(fileKey);
    }

    @Override
    public String urlOf(String fileKey) {
        return fileKey == null ? null : baseUrl + fileKey;
    }

    /** 클라이언트가 업로드 URL로 파일을 올린 상황 */
    public void put(String fileKey) {
        files.add(fileKey);
    }

    public void failDeleteOf(String fileKey) {
        failingDeletes.add(fileKey);
    }

    public void clear() {
        files.clear();
        failingDeletes.clear();
    }
}
