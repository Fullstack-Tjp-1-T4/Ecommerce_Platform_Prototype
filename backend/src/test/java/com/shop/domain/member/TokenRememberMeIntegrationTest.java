package com.shop.domain.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.global.jwt.JwtProperties;
import com.shop.global.jwt.TokenStore;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 토큰 기간과 "로그인 상태 유지": Access 15분, Refresh 유지 안 함 30분 / 유지 7일,
 * 재발급해도 처음 선택한 유지 여부가 이어지는지. (H2 + 메모리 토큰 저장소, 설정은 application.yml 기본값)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TokenRememberMeIntegrationTest {

    private static final String EMAIL = "remember@test.com";
    private static final String PASSWORD = "password123";
    /** 응답 시각과 테스트 시각 사이 오차 허용 */
    private static final long TOLERANCE_MS = Duration.ofMinutes(1).toMillis();

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired MemberRepository memberRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtProperties jwtProperties;
    @Autowired TokenStore tokenStore;

    private Long memberId;

    @BeforeEach
    void setUp() {
        memberRepository.deleteAllInBatch();
        memberId = memberRepository.save(Member.createUser(EMAIL, passwordEncoder.encode(PASSWORD), "홍길동",
                "유지회원", "010-1234-5678")).getId();
    }

    @Test
    @DisplayName("기본 설정값: Access 15분, Refresh 30분, 유지 7일")
    void defaultValidities() {
        assertThat(jwtProperties.accessTokenValidity()).isEqualTo(Duration.ofMinutes(15));
        assertThat(jwtProperties.refreshTokenValidity()).isEqualTo(Duration.ofMinutes(30));
        assertThat(jwtProperties.refreshTokenRememberValidity()).isEqualTo(Duration.ofDays(7));
    }

    @Test
    @DisplayName("로그인 상태 유지 안 함(rememberMe 없음): Access 15분, Refresh 30분")
    void loginWithoutRememberMe() throws Exception {
        JsonNode tokens = login(null);
        assertExpiresIn(tokens.get("accessTokenExpiresIn").asLong(), Duration.ofMinutes(15));
        assertExpiresIn(tokens.get("refreshTokenExpiresIn").asLong(), Duration.ofMinutes(30));
    }

    @Test
    @DisplayName("rememberMe=false도 30분")
    void loginWithRememberMeFalse() throws Exception {
        assertExpiresIn(login(false).get("refreshTokenExpiresIn").asLong(), Duration.ofMinutes(30));
    }

    @Test
    @DisplayName("로그인 상태 유지: Refresh 7일, Access는 그대로 15분")
    void loginWithRememberMe() throws Exception {
        JsonNode tokens = login(true);
        assertExpiresIn(tokens.get("accessTokenExpiresIn").asLong(), Duration.ofMinutes(15));
        assertExpiresIn(tokens.get("refreshTokenExpiresIn").asLong(), Duration.ofDays(7));
    }

    @Test
    @DisplayName("재발급해도 유지 여부가 이어진다: 7일은 계속 7일, 30분은 계속 30분 (두 번 연속 재발급)")
    void reissueKeepsMode() throws Exception {
        JsonNode remembered = reissueOk(reissueOk(login(true).get("refreshToken").asText()).get("refreshToken").asText());
        assertExpiresIn(remembered.get("refreshTokenExpiresIn").asLong(), Duration.ofDays(7));
        assertExpiresIn(remembered.get("accessTokenExpiresIn").asLong(), Duration.ofMinutes(15));

        JsonNode notRemembered = reissueOk(reissueOk(login(false).get("refreshToken").asText()).get("refreshToken").asText());
        assertExpiresIn(notRemembered.get("refreshTokenExpiresIn").asLong(), Duration.ofMinutes(30));
    }

    @Test
    @DisplayName("재발급 후 이전 Refresh Token은 다시 못 쓴다 (rotation 유지)")
    void oldRefreshTokenRejectedAfterReissue() throws Exception {
        String first = login(true).get("refreshToken").asText();
        reissueOk(first);
        reissue(first).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH_003"));
    }

    @Test
    @DisplayName("rem 클레임이 없는 예전 Refresh Token은 유지 안 함(30분)으로 재발급")
    void legacyTokenWithoutRememberClaim() throws Exception {
        String legacy = Jwts.builder()
                .subject(String.valueOf(memberId))
                .claim("type", "refresh")
                .id(UUID.randomUUID().toString())
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + Duration.ofDays(14).toMillis()))
                .signWith(Keys.hmacShaKeyFor(jwtProperties.secret().getBytes(StandardCharsets.UTF_8)), Jwts.SIG.HS256)
                .compact();
        tokenStore.saveRefreshToken(memberId, legacy, Duration.ofDays(14));

        assertExpiresIn(reissueOk(legacy).get("refreshTokenExpiresIn").asLong(), Duration.ofMinutes(30));
    }

    // ===== 도우미 =====

    private static void assertExpiresIn(long expiresAtMillis, Duration expected) {
        long expectedAt = System.currentTimeMillis() + expected.toMillis();
        assertThat(expiresAtMillis).isBetween(expectedAt - TOLERANCE_MS, expectedAt + TOLERANCE_MS);
    }

    private JsonNode login(Boolean rememberMe) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("email", EMAIL, "password", PASSWORD));
        if (rememberMe != null) {
            body.put("rememberMe", rememberMe);
        }
        String response = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("data");
    }

    private ResultActions reissue(String refreshToken) throws Exception {
        return mockMvc.perform(post("/api/auth/reissue").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken))));
    }

    private JsonNode reissueOk(String refreshToken) throws Exception {
        String response = reissue(refreshToken).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("data");
    }
}
