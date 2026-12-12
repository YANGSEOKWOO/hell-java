package com.example.performance_lab.support;

import com.example.performance_lab.storage.InMemoryImageStorage;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;

/** lab-mysql의 blog_test DB를 쓰는 통합 테스트. 테스트마다 모든 테이블을 비우고 시계를 NOW로 되돌린다. */
@SpringBootTest
@ActiveProfiles("test")
@Import(IntegrationTest.ClockOverride.class)
public abstract class IntegrationTest {

    protected static final Instant NOW = Instant.parse("2026-12-12T03:00:00Z");
    protected static final String[] TABLES =
            {"post_views", "post_likes", "post_images", "post_tags", "posts", "members"};

    @TestConfiguration
    static class ClockOverride {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(NOW);
        }
    }

    @Autowired
    protected JdbcClient jdbc;
    @Autowired
    protected MutableClock clock;
    @Autowired
    private WebApplicationContext context;

    @Autowired
    protected InMemoryImageStorage storage;

    protected MockMvc mvc;
    protected Fixtures fx;

    /** 회원 id를 X-Member-Id 헤더 값(TSID 문자열)으로 */
    protected static String header(long memberId) {
        return com.github.f4b6a3.tsid.Tsid.from(memberId).toString();
    }

    @BeforeEach
    void resetState() {
        jdbc.sql("SET FOREIGN_KEY_CHECKS = 0").update();
        for (String t : TABLES) {
            jdbc.sql("TRUNCATE TABLE " + t).update();
        }
        jdbc.sql("SET FOREIGN_KEY_CHECKS = 1").update();
        clock.set(NOW);
        storage.clear();
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        fx = new Fixtures(jdbc);
    }
}
