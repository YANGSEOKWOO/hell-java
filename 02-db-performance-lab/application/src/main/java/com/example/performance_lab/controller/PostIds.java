package com.example.performance_lab.controller;

import com.example.performance_lab.exception.NotFoundException;
import com.github.f4b6a3.tsid.Tsid;

/** 경로의 글 id(TSID 문자열)를 숫자로. 형식이 틀리면 그런 글은 없다고 본다 */
final class PostIds {

    private PostIds() {
    }

    static long parse(String id) {
        if (id == null || !Tsid.isValid(id)) {
            throw new NotFoundException("글을 찾을 수 없습니다.");
        }
        return Tsid.from(id).toLong();
    }
}
