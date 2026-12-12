package com.example.performance_lab.exception;

/** X-Member-Id 헤더가 없는 요청이 회원 전용 기능을 부를 때 */
public class UnauthorizedException extends RuntimeException {
    public UnauthorizedException() {
        super("회원만 사용할 수 있습니다.");
    }
}
