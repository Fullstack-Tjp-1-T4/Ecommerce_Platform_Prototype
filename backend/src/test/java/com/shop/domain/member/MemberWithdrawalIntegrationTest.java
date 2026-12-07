package com.shop.domain.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.member.validator.MemberWithdrawalValidator;
import com.shop.global.exception.CommonErrorCode;
import com.shop.global.exception.CustomException;
import com.shop.global.jwt.TokenStore;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 회원 탈퇴 DELETE /api/members/me 통합 테스트 (H2 + 메모리 토큰 저장소) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(MemberWithdrawalIntegrationTest.BlockingValidatorConfig.class)
class MemberWithdrawalIntegrationTest {

    private static final String PASSWORD = "password123";

    /** 이 memberId로 탈퇴하면 테스트용 validator가 예외를 던진다 (null이면 아무것도 안 함) */
    static final AtomicReference<Long> BLOCKED_MEMBER_ID = new AtomicReference<>();

    /** 다른 도메인(예: 주문)의 "탈퇴 불가" 검사를 흉내 내는 테스트용 빈 */
    @TestConfiguration
    static class BlockingValidatorConfig {
        @Bean
        MemberWithdrawalValidator blockingValidator() {
            return memberId -> {
                if (memberId.equals(BLOCKED_MEMBER_ID.get())) {
                    throw new CustomException(CommonErrorCode.INVALID_INPUT);
                }
            };
        }
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    TokenStore tokenStore;

    @BeforeEach
    void setUp() {
        memberRepository.deleteAllInBatch();
        BLOCKED_MEMBER_ID.set(null);
    }

    @Test
    @DisplayName("성공: is_deleted=true, 이메일·닉네임·이름·전화번호 비식별화, Refresh Token 삭제")
    void withdraw() throws Exception {
        Long memberId = signup("a@test.com", "닉네임A");
        JsonNode tokens = login("a@test.com");
        assertThat(tokenStore.findRefreshToken(memberId)).isPresent();

        withdrawRequest(tokens.get("accessToken").asText(), PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        Member member = memberRepository.findById(memberId).orElseThrow(); // 행은 남아 있다
        assertThat(member.isDeleted()).isTrue();
        assertThat(member.getEmail()).isEqualTo("deleted_" + memberId + "@withdrawn.local");
        assertThat(member.getNickname()).isEqualTo("탈퇴회원_" + memberId);
        assertThat(member.getName()).isEqualTo("탈퇴회원");
        assertThat(member.getPhone()).isNull();
        assertThat(tokenStore.findRefreshToken(memberId)).isEmpty();

        reissueRequest(tokens.get("refreshToken").asText())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_003"));
    }

    @Test
    @DisplayName("비밀번호가 틀리면 400 MEMBER_004, 탈퇴되지 않는다")
    void wrongPassword() throws Exception {
        Long memberId = signup("a@test.com", "닉네임A");
        String accessToken = login("a@test.com").get("accessToken").asText();

        withdrawRequest(accessToken, "wrong-password1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MEMBER_004"));

        assertThat(memberRepository.findById(memberId).orElseThrow().isDeleted()).isFalse();
    }

    @Test
    @DisplayName("관리자는 400 MEMBER_005")
    void admin() throws Exception {
        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        String accessToken = login("admin@test.com").get("accessToken").asText();

        withdrawRequest(accessToken, PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MEMBER_005"));
    }

    @Test
    @DisplayName("토큰 없이 호출하면 401 AUTH_005")
    void withoutToken() throws Exception {
        mockMvc.perform(delete("/api/members/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("password", PASSWORD))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_005"));
    }

    @Test
    @DisplayName("탈퇴 후 같은 이메일로 로그인 401 AUTH_001, 같은 이메일·닉네임으로 재가입은 성공")
    void loginAndSignupAgain() throws Exception {
        Long oldId = signup("a@test.com", "닉네임A");
        withdrawRequest(login("a@test.com").get("accessToken").asText(), PASSWORD)
                .andExpect(status().isOk());

        loginRequest("a@test.com", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_001"));

        Long newId = signup("a@test.com", "닉네임A");
        assertThat(newId).isNotEqualTo(oldId);
        login("a@test.com"); // 새 계정으로는 로그인된다
    }

    @Test
    @DisplayName("탈퇴에 쓴 Access Token으로 다시 호출하면 401 AUTH_003")
    void reuseAccessToken() throws Exception {
        signup("a@test.com", "닉네임A");
        String accessToken = login("a@test.com").get("accessToken").asText();

        withdrawRequest(accessToken, PASSWORD).andExpect(status().isOk());

        withdrawRequest(accessToken, PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_003"));
        mockMvc.perform(get("/api/members/me").header(HttpHeaders.AUTHORIZATION, bearer(accessToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_003"));
    }

    @Test
    @DisplayName("validator가 예외를 던지면 탈퇴가 롤백된다: 회원 정보·토큰 모두 그대로")
    void rollbackWhenValidatorFails() throws Exception {
        Long memberId = signup("a@test.com", "닉네임A");
        JsonNode tokens = login("a@test.com");
        String accessToken = tokens.get("accessToken").asText();
        BLOCKED_MEMBER_ID.set(memberId);

        withdrawRequest(accessToken, PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));

        Member member = memberRepository.findById(memberId).orElseThrow();
        assertThat(member.isDeleted()).isFalse();
        assertThat(member.getEmail()).isEqualTo("a@test.com");
        assertThat(member.getNickname()).isEqualTo("닉네임A");

        // 토큰도 그대로 쓸 수 있다
        mockMvc.perform(get("/api/members/me").header(HttpHeaders.AUTHORIZATION, bearer(accessToken)))
                .andExpect(status().isOk());
        reissueRequest(tokens.get("refreshToken").asText()).andExpect(status().isOk());
    }

    // ===== 도우미 =====

    private ResultActions withdrawRequest(String accessToken, String password) throws Exception {
        return mockMvc.perform(delete("/api/members/me")
                .header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("password", password))));
    }

    private Long signup(String email, String nickname) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", PASSWORD,
                                "name", "홍길동", "nickname", nickname, "phone", "010-1234-5678"))))
                .andExpect(status().isCreated())
                .andReturn();
        return data(result).get("memberId").asLong();
    }

    private ResultActions loginRequest(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email, "password", password))));
    }

    private ResultActions reissueRequest(String refreshToken) throws Exception {
        return mockMvc.perform(post("/api/auth/reissue").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("refreshToken", refreshToken))));
    }

    private JsonNode login(String email) throws Exception {
        return data(loginRequest(email, PASSWORD).andExpect(status().isOk()).andReturn());
    }

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("data");
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
