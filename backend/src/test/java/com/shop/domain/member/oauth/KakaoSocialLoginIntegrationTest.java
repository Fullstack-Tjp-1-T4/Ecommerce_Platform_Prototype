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
 * 카카오 로그인 POST /api/auth/social/kakao 통합 테스트.
 * 실제 카카오는 부르지 않는다: KakaoOAuthClient를 MockRestServiceServer에 묶은 것으로 바꿔 끼운다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.oauth.kakao.client-id=test-rest-api-key")
class KakaoSocialLoginIntegrationTest {

    private static final String TOKEN_URI = "https://kauth.kakao.test/oauth/token";
    private static final String USERINFO_URI = "https://kapi.kakao.test/v2/user/me";
    private static final String REDIRECT_URI = "http://localhost:5173/oauth/kakao/callback";
    private static final String KAKAO_ACCESS_TOKEN = "kakao-access-token";
    private static MockRestServiceServer server;

    @TestBean(name = "kakaoOAuthClient")
    KakaoOAuthClient kakaoOAuthClient;

    static KakaoOAuthClient kakaoOAuthClient() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        return new KakaoOAuthClient(builder, properties(""), new ObjectMapper());
    }

    private static KakaoOAuthProperties properties(String clientSecret) {
        return new KakaoOAuthProperties("test-rest-api-key", clientSecret, List.of(REDIRECT_URI), TOKEN_URI,
                USERINFO_URI, Duration.ofSeconds(3), Duration.ofSeconds(5));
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
    @DisplayName("처음 온 카카오 계정: provider=KAKAO로 가입하고 토큰을 준다. Client Secret이 없으면 보내지 않는다")
    void signUpNewMember() throws Exception {
        server.expect(requestTo(TOKEN_URI))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().formData(tokenForm("auth-code-1")))
                .andRespond(withSuccess(tokenJson(), MediaType.APPLICATION_JSON));
        server.expect(requestTo(USERINFO_URI))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + KAKAO_ACCESS_TOKEN))
                .andRespond(withSuccess(userJson(1001, "new@kakao.com", true, "홍길동"), MediaType.APPLICATION_JSON));

        kakaoLogin("auth-code-1", REDIRECT_URI)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.refreshToken").isNotEmpty());
        server.verify();

        Member member = memberRepository.findByProviderAndProviderId(AuthProvider.KAKAO, "1001").orElseThrow();
        assertThat(member.getEmail()).isEqualTo("new@kakao.com");
        assertThat(member.getNickname()).isEqualTo("홍길동");
        assertThat(member.isSocial()).isTrue();
    }

    @Test
    @DisplayName("Client Secret이 있으면 토큰 교환에 같이 보낸다")
    void sendsClientSecret() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer secretServer = MockRestServiceServer.bindTo(builder).build();
        MultiValueMap<String, String> form = tokenForm("code");
        form.add("client_secret", "test-secret");
        secretServer.expect(requestTo(TOKEN_URI)).andExpect(content().formData(form))
                .andRespond(withSuccess(tokenJson(), MediaType.APPLICATION_JSON));
        secretServer.expect(requestTo(USERINFO_URI))
                .andRespond(withSuccess("{\"id\":1}", MediaType.APPLICATION_JSON));

        new KakaoOAuthClient(builder, properties("test-secret"), new ObjectMapper()).fetchUser("code", REDIRECT_URI);
        secretServer.verify();
    }

    @Test
    @DisplayName("이미 가입한 카카오 계정: 같은 회원으로 로그인하고 새 회원을 만들지 않는다")
    void loginExistingMember() throws Exception {
        expectKakao(2, userJson(1001, "new@kakao.com", true, "홍길동"));

        Long first = memberIdOf(kakaoLogin("code-a", REDIRECT_URI).andExpect(status().isOk()));
        Long second = memberIdOf(kakaoLogin("code-b", REDIRECT_URI).andExpect(status().isOk()));

        assertThat(second).isEqualTo(first);
        assertThat(memberRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("이메일·닉네임을 받지 못해도 가입된다: 회원번호로 만든 이메일과 '카카오회원'을 쓴다")
    void signUpWithoutEmail() throws Exception {
        expectKakao(1, "{\"id\":1002}");

        kakaoLogin("code", REDIRECT_URI).andExpect(status().isOk());

        Member member = memberRepository.findByProviderAndProviderId(AuthProvider.KAKAO, "1002").orElseThrow();
        assertThat(member.getEmail()).isEqualTo("kakao_1002@kakao.local");
        assertThat(member.getNickname()).isEqualTo("카카오회원");
    }

    @Test
    @DisplayName("인증되지 않은 이메일은 쓰지 않는다: 같은 이메일의 일반 회원과 섞이지 않는다")
    void unverifiedEmailIsIgnored() throws Exception {
        saveLocalMember("same@test.com");
        expectKakao(1, userJson(1003, "same@test.com", false, "홍길동"));

        kakaoLogin("code", REDIRECT_URI).andExpect(status().isOk());

        assertThat(memberRepository.findByProviderAndProviderId(AuthProvider.KAKAO, "1003").orElseThrow().getEmail())
                .isEqualTo("kakao_1003@kakao.local");
        assertThat(memberRepository.findByEmail("same@test.com").orElseThrow().isSocial()).isFalse();
    }

    @Test
    @DisplayName("인증된 이메일이 일반 회원과 같으면 자동 연결하지 않고 409 AUTH_008")
    void emailAlreadyRegistered() throws Exception {
        saveLocalMember("same@test.com");
        expectKakao(1, userJson(1004, "same@test.com", true, "홍길동"));

        kakaoLogin("code", REDIRECT_URI)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AUTH_008"));
        assertThat(memberRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("허용 목록에 없는 redirectUri는 400 AUTH_010, 카카오를 부르지 않는다")
    void redirectUriNotAllowed() throws Exception {
        kakaoLogin("code", "https://evil.example.com/oauth/kakao/callback")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AUTH_010"));
        server.verify();
    }

    @Test
    @DisplayName("인가 코드 만료·재사용(invalid_grant)은 400 AUTH_012, 키 설정 오류(invalid_client)는 503 AUTH_007")
    void tokenErrors() throws Exception {
        server.expect(requestTo(TOKEN_URI)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":\"invalid_grant\",\"error_code\":\"KOE320\"}"));
        server.expect(requestTo(TOKEN_URI)).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":\"invalid_client\",\"error_code\":\"KOE010\"}"));

        kakaoLogin("used-code", REDIRECT_URI)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AUTH_012"));
        kakaoLogin("code", REDIRECT_URI)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AUTH_007"));
    }

    @Test
    @DisplayName("카카오 서버 오류와 응답 시간 초과는 502 AUTH_011")
    void kakaoServerErrors() throws Exception {
        server.expect(requestTo(TOKEN_URI)).andRespond(withServerError());
        server.expect(requestTo(TOKEN_URI)).andRespond(withSuccess(tokenJson(), MediaType.APPLICATION_JSON));
        server.expect(requestTo(USERINFO_URI)).andRespond(withException(new SocketTimeoutException("Read timed out")));

        for (int i = 0; i < 2; i++) {
            kakaoLogin("code", REDIRECT_URI)
                    .andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.code").value("AUTH_011"));
        }
    }

    @Test
    @DisplayName("이메일 없이 가입한 회원도 탈퇴한 뒤 같은 카카오 계정으로 다시 가입된다")
    void withdrawAndSignUpAgain() throws Exception {
        expectKakao(2, "{\"id\":1005}");
        String accessToken = data(kakaoLogin("code-1", REDIRECT_URI).andExpect(status().isOk()))
                .get("accessToken").asText();
        Long memberId = memberRepository.findByProviderAndProviderId(AuthProvider.KAKAO, "1005").orElseThrow().getId();

        mockMvc.perform(delete("/api/members/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk());

        Long newId = memberIdOf(kakaoLogin("code-2", REDIRECT_URI).andExpect(status().isOk()));
        assertThat(newId).isNotEqualTo(memberId);
    }

    // ===== 도우미 =====

    private void expectKakao(int times, String userJson) {
        server.expect(ExpectedCount.times(times), requestTo(TOKEN_URI))
                .andRespond(withSuccess(tokenJson(), MediaType.APPLICATION_JSON));
        server.expect(ExpectedCount.times(times), requestTo(USERINFO_URI))
                .andRespond(withSuccess(userJson, MediaType.APPLICATION_JSON));
    }

    private void saveLocalMember(String email) {
        memberRepository.save(Member.createUser(email, passwordEncoder.encode("password123"), "일반회원", "일반닉", null));
    }

    private static MultiValueMap<String, String> tokenForm(String code) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("client_id", "test-rest-api-key");
        form.add("redirect_uri", REDIRECT_URI);
        return form;
    }

    private static String tokenJson() {
        return "{\"access_token\":\"" + KAKAO_ACCESS_TOKEN + "\",\"token_type\":\"bearer\",\"expires_in\":21599}";
    }

    private static String userJson(long id, String email, boolean verified, String nickname) {
        return "{\"id\":" + id + ",\"kakao_account\":{\"email\":\"" + email + "\",\"is_email_valid\":true,"
                + "\"is_email_verified\":" + verified + ",\"profile\":{\"nickname\":\"" + nickname + "\"}}}";
    }

    private ResultActions kakaoLogin(String code, String redirectUri) throws Exception {
        return mockMvc.perform(post("/api/auth/social/kakao")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("code", code, "redirectUri", redirectUri))));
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
