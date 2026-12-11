package com.shop.domain.external;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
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

/**
 * 관리자 외부 상품 API 권한·에러 응답 (GET /api/admin/external-products).
 * 테스트 설정은 Discogs 토큰이 비어 있어 외부로 요청이 나가지 않는다. (관리자도 EXTERNAL_004)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminExternalProductIntegrationTest {

    private static final String PASSWORD = "password123";

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired MemberRepository memberRepository;

    String adminToken;
    String userToken;

    @BeforeEach
    void setUp() throws Exception {
        memberRepository.deleteAllInBatch();
        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        memberRepository.save(Member.createUser("user@test.com", passwordEncoder.encode(PASSWORD),
                "홍길동", "구매자", "010-1234-5678"));
        adminToken = login("admin@test.com");
        userToken = login("user@test.com");
    }

    @AfterEach
    void tearDown() {
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("일반 회원은 403 AUTH_004 (검색·상세), 로그인 안 하면 401 AUTH_005")
    void forbidden() throws Exception {
        mockMvc.perform(get("/api/admin/external-products").param("keyword", "radiohead")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
        mockMvc.perform(get("/api/admin/external-products/104277")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
        mockMvc.perform(get("/api/admin/external-products").param("keyword", "radiohead"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_005"));
    }

    @Test
    @DisplayName("관리자: 입력 오류는 400 COMMON_001 (형식 File·검색어 없음), 토큰이 없으면 503 EXTERNAL_004")
    void adminErrors() throws Exception {
        mockMvc.perform(get("/api/admin/external-products").param("keyword", "x").param("format", "File")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        mockMvc.perform(get("/api/admin/external-products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        mockMvc.perform(get("/api/admin/external-products").param("keyword", "radiohead")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_004"));
    }

    private String login(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).at("/data/accessToken").asText();
    }
}
