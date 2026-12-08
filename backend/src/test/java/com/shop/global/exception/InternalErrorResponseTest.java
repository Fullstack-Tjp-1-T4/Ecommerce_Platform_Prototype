package com.shop.global.exception;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.domain.member.entity.Role;
import com.shop.global.jwt.JwtProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 500 응답에 예외 클래스명·메시지(SQL)·스택트레이스가 나가지 않고 COMMON_002만 나간다 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(InternalErrorResponseTest.BoomController.class)
class InternalErrorResponseTest {

    /** 테스트에서만 쓰는 API: SQL이 담긴 예외를 던진다 */
    @TestConfiguration
    @RestController
    static class BoomController {
        @GetMapping("/api/test-only/boom")
        String boom() {
            throw new IllegalStateException("could not execute statement [select * from member where email='a@test.com']");
        }
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JwtProvider jwtProvider;

    @Test
    @DisplayName("500: code=COMMON_002, message=서버 내부 오류입니다. 내부 정보 없음, X-Trace-Id 있음")
    void internalError() throws Exception {
        String token = jwtProvider.createAccessToken(1L, Role.USER);

        mockMvc.perform(get("/api/test-only/boom").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isInternalServerError())
                .andExpect(header().exists("X-Trace-Id"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("COMMON_002"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류입니다."))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(content().string(not(containsString("IllegalStateException"))))
                .andExpect(content().string(not(containsString("select"))))
                .andExpect(content().string(not(containsString("a@test.com"))))
                .andExpect(content().string(not(containsString("at com.shop"))));
    }
}
