package com.shop.global.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** Swagger 문서(/v3/api-docs)가 토큰 없이 열리고, 회원 API 설명이 들어 있는지 확인 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SwaggerDocsTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Test
    @DisplayName("공개 API는 자물쇠(security) 없음, 로그인 API는 전역 bearerAuth, 에러 코드 설명 포함")
    void apiDocs() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode docs = objectMapper.readTree(body);
        JsonNode paths = docs.get("paths");

        assertThat(docs.at("/components/securitySchemes/bearerAuth/scheme").asText()).isEqualTo("bearer");

        // 공개 API: 빈 security 배열 → Swagger UI에 자물쇠가 안 보임
        for (String path : new String[] {"/api/auth/signup", "/api/auth/login", "/api/auth/reissue"}) {
            JsonNode security = paths.get(path).get("post").get("security");
            assertThat(security).as(path).isNotNull();
            assertThat(security.isEmpty()).as(path).isTrue();
        }
        // 로그인 필요한 API: 전역 security 사용 (operation에 security 없음)
        assertThat(paths.get("/api/members/me").get("get").has("security")).isFalse();

        // 성공 응답 스키마와 에러 코드 설명이 함께 있다
        JsonNode signup = paths.get("/api/auth/signup").get("post").get("responses");
        assertThat(signup.get("201").has("content")).isTrue();
        assertThat(signup.get("409").get("description").asText()).contains("MEMBER_001", "MEMBER_003");

        JsonNode password = paths.get("/api/members/me/password").get("patch").get("responses");
        assertThat(password.get("400").get("description").asText()).contains("MEMBER_004");
        JsonNode withdraw = paths.get("/api/members/me").get("delete");
        assertThat(withdraw.get("responses").get("400").get("description").asText())
                .contains("MEMBER_004", "MEMBER_005");
        assertThat(withdraw.get("description").asText()).contains("axios.delete(url, { data: { password } })");
        assertThat(paths.get("/api/admin/members").get("get").get("responses").get("403")
                .get("description").asText()).contains("AUTH_004");
    }
}
