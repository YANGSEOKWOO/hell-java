package com.example.performance_lab.exception;

/** 작성자가 아닌 회원이 글을 수정·삭제하려 할 때 */
public class ForbiddenException extends RuntimeException {
    public ForbiddenException() {
        super("본인 글만 수정·삭제할 수 있습니다.");
    }
}
