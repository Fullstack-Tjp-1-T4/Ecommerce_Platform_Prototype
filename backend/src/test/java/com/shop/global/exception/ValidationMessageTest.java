package com.shop.global.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** 입력값 오류(COMMON_001) 메시지 이어 붙이기 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ValidationMessageTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Test
    @DisplayName("여러 칸이 틀리면 \"필드: 메시지\"를 필드 이름순으로 \" / \"로 이어 붙인다 (마침표·쉼표가 겹치지 않음)")
    void multipleFieldErrors() throws Exception {
        String message = signup(Map.of("email", "bad", "password", "short", "name", "홍길동",
                "nickname", "검증닉", "phone", "010-1234-5678"));

        assertThat(message).isEqualTo("email: 이메일 형식이 올바르지 않습니다."
                + " / password: 비밀번호는 영문과 숫자를 포함해 공백 없이 8~20자로 입력해 주세요.");
        assertThat(message).doesNotContain("., ");
    }

    @Test
    @DisplayName("한 칸만 틀리면 구분자 없이 \"필드: 메시지\" 하나")
    void singleFieldError() throws Exception {
        String message = signup(Map.of("email", "valid@test.com", "password", "short", "name", "홍길동",
                "nickname", "검증닉", "phone", "010-1234-5678"));

        assertThat(message).isEqualTo("password: 비밀번호는 영문과 숫자를 포함해 공백 없이 8~20자로 입력해 주세요.");
        assertThat(message).doesNotContain(GlobalExceptionHandler.FIELD_ERROR_DELIMITER);
    }

    @Test
    @DisplayName("같은 요청은 항상 같은 순서의 메시지 (필드 이름순)")
    void stableOrder() throws Exception {
        Map<String, String> body = Map.of("email", "bad", "password", "short", "name", "홍길동",
                "nickname", "검증닉", "phone", "123");

        String first = signup(body);
        for (int i = 0; i < 5; i++) {
            assertThat(signup(body)).isEqualTo(first);
        }
        assertThat(first.indexOf("email:")).isLessThan(first.indexOf("password:"));
        assertThat(first.indexOf("password:")).isLessThan(first.indexOf("phone:"));
    }

    private String signup(Map<String, String> body) throws Exception {
        String response = mockMvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(response).get("message").asText();
    }
}
