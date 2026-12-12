package com.example.performance_lab.config;

import com.example.performance_lab.auth.MemberResolver;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger UI: /swagger-ui.html, 문서: /v3/api-docs. prod 프로필에서는 꺼 둔다.
 * 회원 식별 헤더(X-Member-Id)를 Authorize 버튼으로 넣을 수 있게 한다.
 */
@Configuration
public class OpenApiConfig {

    private static final String MEMBER = "member";

    @Bean
    public OpenAPI blogOpenApi() {
        return new OpenAPI()
                .info(new Info().title("기술 블로그 API").version("v1")
                        .description("회원 기능은 X-Member-Id 헤더(회원 id, TSID 문자열)가 필요합니다."))
                .components(new Components().addSecuritySchemes(MEMBER, new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY).in(SecurityScheme.In.HEADER).name(MemberResolver.HEADER)))
                .addSecurityItem(new SecurityRequirement().addList(MEMBER));
    }
}
