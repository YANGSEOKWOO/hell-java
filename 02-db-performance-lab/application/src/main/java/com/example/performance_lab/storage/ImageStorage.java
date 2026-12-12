package com.example.performance_lab.storage;

/** 사진 저장소. 실제 S3 연동은 범위 밖이라 메모리 가짜 구현만 있다. */
public interface ImageStorage {

    /** 클라이언트가 직접 올릴 수 있는 업로드 URL (S3라면 presigned URL) */
    String uploadUrl(String fileKey, String contentType);

    /** 저장소에 파일이 있는지 */
    boolean exists(String fileKey);

    /** 파일을 지운다. 실패하면 예외 */
    void delete(String fileKey);

    /** 파일 키로 사진을 볼 수 있는 URL */
    String urlOf(String fileKey);
}
