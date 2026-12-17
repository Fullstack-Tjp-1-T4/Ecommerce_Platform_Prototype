package com.shop.domain.member;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.entity.Role;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.global.jwt.JwtProperties;
import com.shop.global.jwt.JwtProvider;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 토큰 만료·변조·종류 오용, 탈퇴 회원 차단, 내 정보 수정 필드 제한 (H2 + 메모리 토큰 저장소) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TokenSecurityIntegrationTest {

    private static final String PASSWORD = "password123";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    JwtProperties jwtProperties;

    @BeforeEach
    void setUp() {
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("만료된 Access Token으로 /me 호출하면 401 AUTH_002")
    void expiredAccessToken() throws Exception {
        Long memberId = signup("a@test.com", "닉네임A");
        String expired = providerWith(jwtProperties.secret(), Duration.ofSeconds(-10), Duration.ofDays(14))
                .createAccessToken(memberId, Role.USER);

        me(expired)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("AUTH_002"));
    }

    @Test
    @DisplayName("만료된 Refresh Token으로 reissue하면 401 AUTH_002")
    void expiredRefreshToken() throws Exception {
        Long memberId = signup("a@test.com", "닉네임A");
        String expired = providerWith(jwtProperties.secret(), Duration.ofMinutes(30), Duration.ofSeconds(-10))
                .createRefreshToken(memberId);

        reissue(expired)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_002"));
    }

    @Test
    @DisplayName("다른 키로 서명한 토큰은 401 AUTH_003")
    void wrongSignature() throws Exception {
        Long memberId = signup("a@test.com", "닉네임A");
        String forged = providerWith("another-secret-key-0123456789-abcdefghijklmn", Duration.ofMinutes(30),
                Duration.ofDays(14)).createAccessToken(memberId, Role.ADMIN);

        me(forged)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_003"));
    }

    @Test
    @DisplayName("payload의 role을 USER → ADMIN으로 바꾼 토큰은 401 AUTH_003 (관리자 API 접근 불가)")
    void tamperedPayload() throws Exception {
        signup("a@test.com", "닉네임A");
        String accessToken = login("a@test.com").get("accessToken").asText();

        String[] parts = accessToken.split("\\.");
        Base64.Decoder decoder = Base64.getUrlDecoder();
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        String payload = new String(decoder.decode(parts[1]), StandardCharsets.UTF_8)
                .replace("\"role\":\"USER\"", "\"role\":\"ADMIN\"");
        String tampered = parts[0] + "." + encoder.encodeToString(payload.getBytes(StandardCharsets.UTF_8))
                + "." + parts[2];

        mockMvc.perform(get("/api/admin/members").header(HttpHeaders.AUTHORIZATION, bearer(tampered)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_003"));
    }

    @Test
    @DisplayName("Refresh Token을 Access 자리에, Access Token을 reissue에 쓰면 401 AUTH_003")
    void wrongTokenType() throws Exception {
        signup("a@test.com", "닉네임A");
        JsonNode tokens = login("a@test.com");

        me(tokens.get("refreshToken").asText())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_003"));

        reissue(tokens.get("accessToken").asText())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_003"));
    }

    @Test
    @DisplayName("탈퇴 회원은 로그인 401 AUTH_001, 탈퇴 전에 받은 Refresh Token으로 재발급 401 AUTH_003")
    void withdrawnMember() throws Exception {
        Long memberId = signup("a@test.com", "닉네임A");
        String refreshToken = login("a@test.com").get("refreshToken").asText();

        Member member = memberRepository.findById(memberId).orElseThrow();
        member.withdraw();
        memberRepository.save(member);

        loginRequest("a@test.com", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_001"));

        reissue(refreshToken)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_003"));
    }

    @Test
    @DisplayName("PATCH /me에 email·role·password를 보내도 바뀌지 않는다")
    void updateIgnoresProtectedFields() throws Exception {
        signup("a@test.com", "닉네임A");
        String accessToken = login("a@test.com").get("accessToken").asText();

        Map<String, String> body = Map.of(
                "nickname", "새닉네임", "email", "hacker@test.com", "role", "ADMIN", "password", "hacked1234");
        mockMvc.perform(patch("/api/members/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("새닉네임"))
                .andExpect(jsonPath("$.data.email").value("a@test.com"))
                .andExpect(jsonPath("$.data.role").value("USER"));

        // 비밀번호도 그대로
        loginRequest("a@test.com", PASSWORD).andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/members").header(HttpHeaders.AUTHORIZATION, bearer(accessToken)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
    }

    // ===== 도우미 =====

    private static JwtProvider providerWith(String secret, Duration accessValidity, Duration refreshValidity) {
        return new JwtProvider(new JwtProperties(secret, accessValidity, refreshValidity, Duration.ofDays(7)));
    }

    private Long signup(String email, String nickname) throws Exception {
        Map<String, String> body = Map.of(
                "email", email, "password", PASSWORD, "name", "홍길동", "nickname", nickname);
        String response = mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(response).get("data").get("memberId").asLong();
    }

    private ResultActions loginRequest(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))));
    }

    private JsonNode login(String email) throws Exception {
        String response = loginRequest(email, PASSWORD).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(response).get("data");
    }

    private ResultActions me(String accessToken) throws Exception {
        return mockMvc.perform(get("/api/members/me").header(HttpHeaders.AUTHORIZATION, bearer(accessToken)));
    }

    private ResultActions reissue(String refreshToken) throws Exception {
        return mockMvc.perform(post("/api/auth/reissue").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken))));
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
