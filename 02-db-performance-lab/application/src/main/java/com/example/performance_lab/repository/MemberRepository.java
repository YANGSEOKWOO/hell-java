package com.example.performance_lab.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class MemberRepository {

    private final JdbcClient jdbc;

    public boolean exists(long id) {
        return jdbc.sql("SELECT EXISTS(SELECT 1 FROM members WHERE id = ?)").param(id).query(Boolean.class).single();
    }
}
