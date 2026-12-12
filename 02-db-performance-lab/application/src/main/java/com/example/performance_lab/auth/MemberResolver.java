package com.example.performance_lab.auth;

import com.example.performance_lab.exception.UnauthorizedException;
import com.example.performance_lab.repository.MemberRepository;
import com.github.f4b6a3.tsid.Tsid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * X-Member-Id 헤더로 회원을 식별한다. 실제 인증이 아니라 이번 단계의 간이 식별이다.
 * 헤더가 없거나, 형식이 틀리거나, 없는 회원이면 비회원으로 본다.
 */
@Component
@RequiredArgsConstructor
public class MemberResolver {

    public static final String HEADER = "X-Member-Id";

    private final MemberRepository members;

    /** 회원이면 id, 비회원이면 null */
    public Long resolve(String header) {
        if (header == null || header.isBlank() || !Tsid.isValid(header.strip())) {
            return null;
        }
        long id = Tsid.from(header.strip()).toLong();
        return members.exists(id) ? id : null;
    }

    /** 회원 전용 기능: 비회원이면 401 */
    public long require(String header) {
        Long id = resolve(header);
        if (id == null) {
            throw new UnauthorizedException();
        }
        return id;
    }
}
