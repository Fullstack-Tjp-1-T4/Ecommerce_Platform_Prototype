package com.shop.global.config;

import com.shop.global.file.LocalFileStorageService;
import com.shop.global.jwt.JwtAccessDeniedHandler;
import com.shop.global.jwt.JwtAuthenticationEntryPoint;
import com.shop.global.jwt.JwtAuthenticationFilter;
import com.shop.global.jwt.JwtProvider;
import com.shop.global.jwt.TokenStore;
import com.shop.global.log.MdcTraceIdFilter;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * 보안 설정. 비회원 허용 URL을 추가하려면 직접 고치지 말고 팀장(백엔드1)에게 요청한다.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    /** 누구나 호출 가능 (인증 API) */
    private static final String[] AUTH_PUBLIC = {
            "/api/auth/signup", "/api/auth/login", "/api/auth/reissue", "/api/auth/social/*",
            "/api/auth/find-account"
    };

    /** 누구나 호출 가능 (Swagger, 에러 페이지) */
    private static final String[] DOCS_PUBLIC = {
            "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**", "/error"
    };

    /**
     * 비회원도 GET 조회 가능 (상품 리뷰 목록 GET /api/products/{productId}/reviews 포함).
     * SwaggerConfig도 이 목록으로 자물쇠를 빼므로, 여기만 고치면 문서도 같이 맞춰진다.
     * /uploads/**: 업로드한 이미지 파일 (GET만 공개, 업로드는 ADMIN API로만)
     */
    static final String[] GET_PUBLIC = {
            "/api/categories", "/api/products/**", "/api/group-buys/**",
            LocalFileStorageService.URL_PATH + "/**"
    };

    private final JwtProvider jwtProvider;
    private final TokenStore tokenStore;
    private final JwtAuthenticationEntryPoint authenticationEntryPoint;
    private final JwtAccessDeniedHandler accessDeniedHandler;
    private final CorsProperties corsProperties;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(handler -> handler
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(AUTH_PUBLIC).permitAll()
                        .requestMatchers(DOCS_PUBLIC).permitAll()
                        .requestMatchers(HttpMethod.GET, GET_PUBLIC).permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        // 리뷰 작성은 USER만 (설계서 7장). 수정·삭제의 작성자 확인은 리뷰 서비스가 한다
                        .requestMatchers("/api/reviews/**").hasRole("USER")
                        // 그 밖(장바구니·주문·결제·내 정보·로그아웃)은 로그인만 필요. API별 확인: SecurityAccessTest
                        .anyRequest().authenticated())
                // @Component가 아닌 new로 만들어 넣는다 (서블릿 필터 이중 등록 방지)
                .addFilterBefore(new JwtAuthenticationFilter(jwtProvider, tokenStore),
                        UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * CORS: 허용 origin은 CORS_ALLOWED_ORIGINS(쉼표 구분, 기본 http://localhost:5173).
     * 쿠키·인증 헤더를 보낼 수 있게 allowCredentials=true라서 origin에 "*"는 쓸 수 없다. (주소를 정확히 적는다)
     * 프론트가 응답 헤더 X-Trace-Id를 읽을 수 있게 노출한다.
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(corsProperties.allowedOrigins().stream()
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE, HttpHeaders.ACCEPT,
                "X-Requested-With"));
        config.setExposedHeaders(List.of(MdcTraceIdFilter.TRACE_ID_HEADER));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
