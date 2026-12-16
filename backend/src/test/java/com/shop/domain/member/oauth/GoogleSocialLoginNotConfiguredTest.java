package com.shop.domain.member.oauth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** 구글 키가 비어 있어도 서버는 뜨고, 구글 로그인만 503 AUTH_007 (외부 호출 없음) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GoogleSocialLoginNotConfiguredTest {

    @Autowired MockMvc mockMvc;

    @Test
    @DisplayName("GOOGLE_CLIENT_ID·SECRET이 비어 있으면 503 AUTH_007")
    void notConfigured() throws Exception {
        mockMvc.perform(post("/api/auth/social/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"code\",\"redirectUri\":\"http://localhost:5173/oauth/google/callback\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AUTH_007"));
    }
}
