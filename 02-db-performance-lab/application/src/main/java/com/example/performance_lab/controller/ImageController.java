package com.example.performance_lab.controller;

import com.example.performance_lab.auth.MemberResolver;
import com.example.performance_lab.dto.UploadUrlRequest;
import com.example.performance_lab.dto.UploadUrlResponse;
import com.example.performance_lab.service.ImageService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ImageController {

    private final ImageService imageService;
    private final MemberResolver memberResolver;

    @PostMapping("/images/upload-url")
    public UploadUrlResponse issue(@RequestHeader(value = MemberResolver.HEADER, required = false) String member,
                                   @Valid @RequestBody UploadUrlRequest request) {
        return imageService.issue(memberResolver.require(member), request);
    }
}
