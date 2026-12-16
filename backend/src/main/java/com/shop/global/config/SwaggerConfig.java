package com.shop.global.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.AntPathMatcher;

/**
 * Swagger UI: http://localhost:8080/swagger-ui.html
 * 오른쪽 위 Authorize 버튼에 로그인으로 받은 accessToken을 넣으면 ("Bearer " 없이) 인증 API를 시험할 수 있다.
 * 서버 주소는 상대 경로 "/"로 둔다. 자동으로 만들면 운영(Caddy 뒤)에서 http://로 잡혀,
 * https 페이지의 Swagger가 보내는 요청이 브라우저에서 막힌다(mixed content). "/"면 지금 연 주소(https)로 보낸다.
 */
@Configuration
public class SwaggerConfig {

    private static final String BEARER_AUTH = "bearerAuth";

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("해외직구 공동구매 플랫폼 API")
                        .description("4팀(해외직구팀) 백엔드 API 명세")
                        .version("v1"))
                .servers(List.of(new Server().url("/").description("지금 연 주소")))
                .components(new Components().addSecuritySchemes(BEARER_AUTH,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
    }

    /**
     * 비회원 공개 조회 API(SecurityConfig.GET_PUBLIC과 같은 경로의 GET)는 자물쇠를 뺀다.
     * 각 컨트롤러에 @SecurityRequirements를 붙이지 않아도 되고, 공개 경로가 바뀌면 문서도 같이 바뀐다.
     */
    @Bean
    public OpenApiCustomizer publicGetApisWithoutLock() {
        AntPathMatcher matcher = new AntPathMatcher();
        return openApi -> {
            if (openApi.getPaths() == null) {
                return;
            }
            openApi.getPaths().forEach((path, item) -> {
                boolean publicGet = item.getGet() != null
                        && Arrays.stream(SecurityConfig.GET_PUBLIC).anyMatch(pattern -> matcher.match(pattern, path));
                if (publicGet) {
                    item.getGet().setSecurity(new ArrayList<>()); // 빈 배열 = 자물쇠 없음
                }
            });
        };
    }
}
