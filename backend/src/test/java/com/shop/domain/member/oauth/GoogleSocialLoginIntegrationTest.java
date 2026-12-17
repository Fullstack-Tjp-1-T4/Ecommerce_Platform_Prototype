package com.shop.domain.member.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.member.entity.AuthProvider;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * 구글 로그인 POST /api/auth/social/google 통합 테스트.
 * 실제 구글은 부르지 않는다: GoogleOAuthClient를 MockRestServiceServer에 묶은 것으로 바꿔 끼운다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "app.oauth.google.client-id=test-client-id",
        "app.oauth.google.client-secret=test-client-secret"
})
class GoogleSocialLoginIntegrationTest {

    private static final String TOKEN_URI = "https://oauth2.google.test/token";
    private static final String USERINFO_URI = "https://openidconnect.google.test/v1/userinfo";
    private static final String REDIRECT_URI = "http://localhost:5173/oauth/google/callback";
    private static final String GOOGLE_ACCESS_TOKEN = "google-access-token";
    private static MockRestServiceServer server;

    @TestBean(name = "googleOAuthClient")
    GoogleOAuthClient googleOAuthClient;

    static GoogleOAuthClient googleOAuthClient() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        GoogleOAuthProperties properties = new GoogleOAuthProperties("test-client-id", "test-client-secret",
                List.of(REDIRECT_URI), TOKEN_URI, USERINFO_URI, Duration.ofSeconds(3), Duration.ofSeconds(5));
        return new GoogleOAuthClient(builder, properties, new ObjectMapper());
    }

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired MemberRepository memberRepository;
    @Autowired PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        server.reset();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("처음 온 구글 계정: provider=GOOGLE로 가입하고 일반 로그인과 같은 토큰을 준다. 구글에는 코드·redirect_uri를 보낸다")
    void signUpNewMember() throws Exception {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", "auth-code-1");
        form.add("client_id", "test-client-id");
        form.add("client_secret", "test-client-secret");
        form.add("redirect_uri", REDIRECT_URI);
        server.expect(requestTo(TOKEN_URI))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().formData(form))
                .andRespond(withSuccess(tokenJson(), MediaType.APPLICATION_JSON));
        server.expect(requestTo(USERINFO_URI))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + GOOGLE_ACCESS_TOKEN))
                .andRespond(withSuccess(userJson("google-sub-1", "new@gmail.com", true, "홍길동"),
                        MediaType.APPLICATION_JSON));

        socialLogin("google", "auth-code-1", REDIRECT_URI)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.grantType").value("Bearer"))
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.data.accessTokenExpiresIn").isNumber());
        server.verify();

        Member member = memberRepository.findByProviderAndProviderId(AuthProvider.GOOGLE, "google-sub-1").orElseThrow();
        assertThat(member.getEmail()).isEqualTo("new@gmail.com");
        assertThat(member.getNickname()).isEqualTo("홍길동");
        assertThat(member.getName()).isEqualTo("홍길동");
        assertThat(member.getPhone()).isNull();
        assertThat(member.isSocial()).isTrue();
        // 무작위 비밀번호라 이메일 로그인은 안 된다
        loginRequest("new@gmail.com", "password123").andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("이미 가입한 구글 계정: 같은 회원으로 로그인하고 새 회원을 만들지 않는다")
    void loginExistingMember() throws Exception {
        expectGoogle(2, userJson("google-sub-1", "new@gmail.com", true, "홍길동"));

        Long first = memberIdOf(socialLogin("google", "code-a", REDIRECT_URI).andExpect(status().isOk()));
        Long second = memberIdOf(socialLogin("google", "code-b", REDIRECT_URI).andExpect(status().isOk()));

        assertThat(second).isEqualTo(first);
        assertThat(memberRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("소셜 로그인도 rememberMe=true면 Refresh 7일, 없으면 30분")
    void rememberMe() throws Exception {
        expectGoogle(2, userJson("google-sub-1", "new@gmail.com", true, "홍길동"));

        long remembered = data(mockMvc.perform(post("/api/auth/social/{provider}", "google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("code", "code-a", "redirectUri", REDIRECT_URI, "rememberMe", true))))
                .andExpect(status().isOk())).get("refreshTokenExpiresIn").asLong();
        long normal = data(socialLogin("google", "code-b", REDIRECT_URI).andExpect(status().isOk()))
                .get("refreshTokenExpiresIn").asLong();

        long now = System.currentTimeMillis();
        assertThat(remembered).isBetween(now + java.time.Duration.ofDays(7).minusMinutes(1).toMillis(),
                now + java.time.Duration.ofDays(7).plusMinutes(1).toMillis());
        assertThat(normal).isBetween(now + java.time.Duration.ofMinutes(29).toMillis(),
                now + java.time.Duration.ofMinutes(31).toMillis());
    }

    @Test
    @DisplayName("같은 이메일의 일반 회원이 있으면 자동 연결하지 않고 409 AUTH_008")
    void emailAlreadyRegistered() throws Exception {
        memberRepository.save(Member.createUser("same@gmail.com", passwordEncoder.encode("password123"),
                "일반회원", "일반닉", null));
        expectGoogle(1, userJson("google-sub-2", "same@gmail.com", true, "홍길동"));

        socialLogin("google", "code", REDIRECT_URI)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AUTH_008"));

        assertThat(memberRepository.count()).isEqualTo(1);
        assertThat(memberRepository.findByEmail("same@gmail.com").orElseThrow().isSocial()).isFalse();
    }

    @Test
    @DisplayName("email_verified가 true가 아니면 400 AUTH_009, 가입하지 않는다")
    void emailNotVerified() throws Exception {
        expectGoogle(1, userJson("google-sub-3", "unverified@gmail.com", false, "홍길동"));

        socialLogin("google", "code", REDIRECT_URI)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AUTH_009"));
        assertThat(memberRepository.count()).isZero();
    }

    @Test
    @DisplayName("허용 목록에 없는 redirectUri는 400 AUTH_010, 구글을 부르지 않는다")
    void redirectUriNotAllowed() throws Exception {
        socialLogin("google", "code", "https://evil.example.com/oauth/google/callback")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AUTH_010"));
        server.verify(); // 기대한 호출이 없음 = 아무 요청도 가지 않음
    }

    @Test
    @DisplayName("인가 코드 만료·재사용(invalid_grant)은 400 AUTH_012")
    void invalidGrant() throws Exception {
        server.expect(requestTo(TOKEN_URI)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":\"invalid_grant\",\"error_description\":\"Bad Request\"}"));

        socialLogin("google", "used-code", REDIRECT_URI)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AUTH_012"));
    }

    @Test
    @DisplayName("구글 서버 오류는 502 AUTH_011")
    void googleServerError() throws Exception {
        server.expect(requestTo(TOKEN_URI)).andRespond(withServerError());

        socialLogin("google", "code", REDIRECT_URI)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("AUTH_011"));
    }

    @Test
    @DisplayName("구글 응답 시간 초과는 502 AUTH_011")
    void googleTimeout() throws Exception {
        server.expect(requestTo(TOKEN_URI)).andRespond(withSuccess(tokenJson(), MediaType.APPLICATION_JSON));
        server.expect(requestTo(USERINFO_URI)).andRespond(withException(new SocketTimeoutException("Read timed out")));

        socialLogin("google", "code", REDIRECT_URI)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("AUTH_011"));
    }

    @Test
    @DisplayName("카카오 키가 없으면 503 AUTH_007, 없는 provider는 404")
    void unsupportedProviders() throws Exception {
        socialLogin("kakao", "code", "http://localhost:5173/oauth/kakao/callback")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AUTH_007"));
        socialLogin("naver", "code", REDIRECT_URI)
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("코드가 비어 있으면 400 COMMON_001")
    void blankCode() throws Exception {
        socialLogin("google", "", REDIRECT_URI)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
    }

    @Test
    @DisplayName("닉네임이 이미 있으면 숫자 접미사를 붙인다")
    void nicknameSuffix() throws Exception {
        memberRepository.save(Member.createUser("other@test.com", passwordEncoder.encode("password123"),
                "다른회원", "홍길동", null));
        expectGoogle(1, userJson("google-sub-4", "hong@gmail.com", true, "홍길동"));

        socialLogin("google", "code", REDIRECT_URI).andExpect(status().isOk());

        assertThat(memberRepository.findByEmail("hong@gmail.com").orElseThrow().getNickname()).isEqualTo("홍길동2");
    }

    @Test
    @DisplayName("구글 회원: 비밀번호 변경은 400 MEMBER_006, 탈퇴는 비밀번호 없이 되고 provider_id가 비워져 같은 계정으로 다시 가입된다")
    void socialMemberPasswordAndWithdraw() throws Exception {
        expectGoogle(2, userJson("google-sub-5", "bye@gmail.com", true, "탈퇴할회원"));
        JsonNode tokens = data(socialLogin("google", "code-1", REDIRECT_URI).andExpect(status().isOk()));
        String accessToken = tokens.get("accessToken").asText();
        Long memberId = memberRepository.findByEmail("bye@gmail.com").orElseThrow().getId();

        mockMvc.perform(patch("/api/members/me/password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("currentPassword", "anything1", "newPassword", "newPassword1"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MEMBER_006"));

        mockMvc.perform(delete("/api/members/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk());

        Member withdrawn = memberRepository.findById(memberId).orElseThrow();
        assertThat(withdrawn.isDeleted()).isTrue();
        assertThat(withdrawn.getProviderId()).isNull();
        assertThat(withdrawn.getEmail()).isEqualTo("deleted_" + memberId + "@withdrawn.local");

        // 같은 구글 계정으로 다시 오면 409가 아니라 새 회원으로 가입된다
        Long newId = memberIdOf(socialLogin("google", "code-2", REDIRECT_URI).andExpect(status().isOk()));
        assertThat(newId).isNotEqualTo(memberId);
    }

    @Test
    @DisplayName("일반 회원 탈퇴는 그대로 비밀번호가 필요하다: 본문이 없으면 400 MEMBER_004")
    void localMemberWithdrawNeedsPassword() throws Exception {
        memberRepository.save(Member.createUser("local@test.com", passwordEncoder.encode("password123"),
                "일반회원", "일반닉", null));
        String accessToken = data(loginRequest("local@test.com", "password123").andExpect(status().isOk()))
                .get("accessToken").asText();

        mockMvc.perform(delete("/api/members/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MEMBER_004"));
        assertThat(memberRepository.findByEmail("local@test.com").orElseThrow().isDeleted()).isFalse();
    }

    // ===== 도우미 =====

    /** 토큰 교환·사용자 정보 조회를 times번 성공으로 응답 */
    private void expectGoogle(int times, String userJson) {
        server.expect(ExpectedCount.times(times), requestTo(TOKEN_URI))
                .andRespond(withSuccess(tokenJson(), MediaType.APPLICATION_JSON));
        server.expect(ExpectedCount.times(times), requestTo(USERINFO_URI))
                .andRespond(withSuccess(userJson, MediaType.APPLICATION_JSON));
    }

    private static String tokenJson() {
        return "{\"access_token\":\"" + GOOGLE_ACCESS_TOKEN + "\",\"token_type\":\"Bearer\",\"expires_in\":3599}";
    }

    private static String userJson(String sub, String email, boolean verified, String name) {
        return "{\"sub\":\"" + sub + "\",\"email\":\"" + email + "\",\"email_verified\":" + verified
                + ",\"name\":\"" + name + "\"}";
    }

    private ResultActions socialLogin(String provider, String code, String redirectUri) throws Exception {
        return mockMvc.perform(post("/api/auth/social/{provider}", provider)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("code", code, "redirectUri", redirectUri))));
    }

    private ResultActions loginRequest(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email, "password", password))));
    }

    private Long memberIdOf(ResultActions result) throws Exception {
        String accessToken = data(result).get("accessToken").asText();
        String payload = accessToken.split("\\.")[1];
        JsonNode claims = objectMapper.readTree(java.util.Base64.getUrlDecoder().decode(payload));
        return Long.valueOf(claims.get("sub").asText());
    }

    private JsonNode data(ResultActions result) throws Exception {
        String body = result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).get("data");
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
