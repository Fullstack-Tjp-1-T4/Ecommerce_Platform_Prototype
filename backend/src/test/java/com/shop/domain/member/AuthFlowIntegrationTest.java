package com.shop.domain.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** 인증 흐름 통합 테스트 (H2 + 메모리 토큰 저장소, MySQL·Redis 불필요) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthFlowIntegrationTest {

    private static final String PASSWORD = "password123";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("1. 회원가입 201 → 같은 이메일 409 MEMBER_001 → 같은 닉네임 409 MEMBER_003")
    void signup() throws Exception {
        signupRequest("a@test.com", "닉네임A")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.memberId").isNumber());

        signupRequest("a@test.com", "닉네임B")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("MEMBER_001"));

        signupRequest("b@test.com", "닉네임A")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEMBER_003"));
    }

    @Test
    @DisplayName("2. 로그인 성공 시 토큰 발급, 비밀번호가 틀리면 401 AUTH_001")
    void login() throws Exception {
        signupRequest("a@test.com", "닉네임A");

        loginRequest("a@test.com", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.grantType").value("Bearer"))
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.data.accessTokenExpiresIn").isNumber());

        loginRequest("a@test.com", "wrong-password")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_001"));

        // 없는 이메일도 같은 코드
        loginRequest("none@test.com", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_001"));
    }

    @Test
    @DisplayName("3. 토큰으로 /me 200, 토큰 없으면 401 AUTH_005, 이상한 토큰이면 401 AUTH_003")
    void me() throws Exception {
        signupRequest("a@test.com", "닉네임A");
        String accessToken = login("a@test.com").get("accessToken").asText();

        mockMvc.perform(get("/api/members/me").header(HttpHeaders.AUTHORIZATION, bearer(accessToken)))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Trace-Id"))
                .andExpect(jsonPath("$.data.email").value("a@test.com"))
                .andExpect(jsonPath("$.data.role").value("USER"));

        mockMvc.perform(get("/api/members/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_005"));

        mockMvc.perform(get("/api/members/me").header(HttpHeaders.AUTHORIZATION, bearer("abc.def.ghi")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_003"));
    }

    @Test
    @DisplayName("4. reissue로 새 토큰 발급, 이미 쓴 Refresh Token으로 다시 요청하면 401")
    void reissue() throws Exception {
        signupRequest("a@test.com", "닉네임A");
        JsonNode tokens = login("a@test.com");
        String oldRefreshToken = tokens.get("refreshToken").asText();

        MvcResult result = reissueRequest(oldRefreshToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andReturn();
        String newRefreshToken = data(result).get("refreshToken").asText();
        assertThat(newRefreshToken).isNotEqualTo(oldRefreshToken);

        reissueRequest(oldRefreshToken)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_003"));

        // 새 Refresh Token은 정상 사용 가능
        reissueRequest(newRefreshToken).andExpect(status().isOk());
    }

    @Test
    @DisplayName("5. logout 후 같은 Access Token으로 /me 호출하면 401 AUTH_003")
    void logout() throws Exception {
        signupRequest("a@test.com", "닉네임A");
        JsonNode tokens = login("a@test.com");
        String accessToken = tokens.get("accessToken").asText();

        mockMvc.perform(post("/api/auth/logout").header(HttpHeaders.AUTHORIZATION, bearer(accessToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/api/members/me").header(HttpHeaders.AUTHORIZATION, bearer(accessToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_003"));

        // 로그아웃하면 Refresh Token도 못 쓴다
        reissueRequest(tokens.get("refreshToken").asText())
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("6. USER가 /api/admin/members 호출하면 403 AUTH_004, ADMIN은 200")
    void adminOnly() throws Exception {
        signupRequest("a@test.com", "닉네임A");
        String userToken = login("a@test.com").get("accessToken").asText();

        mockMvc.perform(get("/api/admin/members").header(HttpHeaders.AUTHORIZATION, bearer(userToken)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));

        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        String adminToken = login("admin@test.com").get("accessToken").asText();

        mockMvc.perform(get("/api/admin/members").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.hasNext").value(false));
    }

    @Test
    @DisplayName("7. 이메일 형식이 틀리면 400 COMMON_001")
    void invalidEmail() throws Exception {
        signupRequest("not-an-email", "닉네임A")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"))
                .andExpect(jsonPath("$.message").value(startsWith("email: ")));

        // 잘못된 JSON도 COMMON_001
        mockMvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content("{broken"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
    }

    @Test
    @DisplayName("7-1. 비밀번호에 숫자나 영문이 없거나, 전화번호 형식이 틀리면 400 COMMON_001")
    void invalidPasswordAndPhone() throws Exception {
        for (String badPassword : new String[] {"onlyletters", "12345678", "abc 12345", "a1b2c3"}) {
            signupRequest(Map.of("email", "a@test.com", "password", badPassword,
                    "name", "홍길동", "nickname", "닉네임A"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON_001"))
                    .andExpect(jsonPath("$.message")
                            .value("password: 비밀번호는 영문과 숫자를 포함해 공백 없이 8~20자로 입력해 주세요."));
        }

        signupRequest(Map.of("email", "a@test.com", "password", PASSWORD,
                "name", "홍길동", "nickname", "닉네임A", "phone", "02-123"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(startsWith("phone: ")));

        // 하이픈 없는 번호는 허용
        signupRequest(Map.of("email", "a@test.com", "password", PASSWORD,
                "name", "홍길동", "nickname", "닉네임A", "phone", "01012345678"))
                .andExpect(status().isCreated());

        String accessToken = login("a@test.com").get("accessToken").asText();
        mockMvc.perform(patch("/api/members/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("phone", "abc"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(startsWith("phone: ")));
    }

    @Test
    @DisplayName("8. 아직 없는 공개 URL(GET /api/products)은 토큰 없이 호출해도 401이 아니라 404")
    void publicUrlIsNotUnauthorized() throws Exception {
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMMON_003"));

        mockMvc.perform(get("/api/group-buys/1"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("내 정보 수정: 닉네임 변경, 다른 회원 닉네임이면 409 MEMBER_003")
    void updateMyInfo() throws Exception {
        signupRequest("a@test.com", "닉네임A");
        signupRequest("b@test.com", "닉네임B");
        String accessToken = login("a@test.com").get("accessToken").asText();

        mockMvc.perform(patch("/api/members/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("nickname", "새닉네임", "phone", "010-0000-0000"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("새닉네임"))
                .andExpect(jsonPath("$.data.phone").value("010-0000-0000"));

        mockMvc.perform(patch("/api/members/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("nickname", "닉네임B"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEMBER_003"));
    }

    @Test
    @DisplayName("비밀번호 변경: 현재 비밀번호가 틀리면 400 MEMBER_004, 맞으면 변경 후 새 비밀번호로만 로그인, 기존 Refresh Token은 무효")
    void changePassword() throws Exception {
        signupRequest("a@test.com", "닉네임A");
        JsonNode tokens = login("a@test.com");
        String accessToken = tokens.get("accessToken").asText();

        changePasswordRequest(accessToken, "wrong-password", "newPassword123")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MEMBER_004"));

        // 새 비밀번호 검증 실패 (8자 미만)
        changePasswordRequest(accessToken, PASSWORD, "short1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"))
                .andExpect(jsonPath("$.message").value(startsWith("newPassword: ")));

        changePasswordRequest(accessToken, PASSWORD, "newPassword123")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        loginRequest("a@test.com", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_001"));
        loginRequest("a@test.com", "newPassword123").andExpect(status().isOk());

        // 변경 전에 받은 Refresh Token은 더 못 쓴다
        reissueRequest(tokens.get("refreshToken").asText())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_003"));
    }

    @Test
    @DisplayName("비밀번호 변경: 토큰 없이 호출하면 401 AUTH_005")
    void changePasswordWithoutToken() throws Exception {
        mockMvc.perform(patch("/api/members/me/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("currentPassword", PASSWORD, "newPassword", "newPassword123"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_005"));
    }

    // ===== 도우미 =====

    private org.springframework.test.web.servlet.ResultActions changePasswordRequest(
            String accessToken, String currentPassword, String newPassword) throws Exception {
        return mockMvc.perform(patch("/api/members/me/password")
                .header(HttpHeaders.AUTHORIZATION, bearer(accessToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("currentPassword", currentPassword, "newPassword", newPassword))));
    }

    private org.springframework.test.web.servlet.ResultActions signupRequest(String email, String nickname)
            throws Exception {
        return signupRequest(Map.of(
                "email", email, "password", PASSWORD, "name", "홍길동", "nickname", nickname));
    }

    private org.springframework.test.web.servlet.ResultActions signupRequest(Map<String, String> body)
            throws Exception {
        return mockMvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(json(body)));
    }

    private org.springframework.test.web.servlet.ResultActions loginRequest(String email, String password)
            throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email, "password", password))));
    }

    private org.springframework.test.web.servlet.ResultActions reissueRequest(String refreshToken) throws Exception {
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
