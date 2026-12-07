package com.shop.domain.member;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.support.MutableClock;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 로그인 시도 제한: 같은 이메일 5번 연속 실패 → 10분 동안 429 AUTH_006 */
@SpringBootTest(properties = {"app.login-attempt.max-failures=5", "app.login-attempt.lock-duration=10m"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(LoginAttemptIntegrationTest.ClockConfig.class)
class LoginAttemptIntegrationTest {

    private static final String PASSWORD = "password123";

    /** 실제 시계 대신 시간을 앞으로 보낼 수 있는 시계를 쓴다 */
    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(Instant.parse("2026-12-07T00:00:00Z"));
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
    MutableClock clock;

    @Autowired
    Clock injectedClock;

    @BeforeEach
    void setUp() {
        memberRepository.deleteAllInBatch();
        clock.advance(Duration.ofDays(1)); // 이전 테스트의 실패 기록이 모두 만료되게
        memberRepository.save(Member.createUser("a@test.com", passwordEncoder.encode(PASSWORD), "홍길동", "닉네임A", null));
        memberRepository.save(Member.createUser("b@test.com", passwordEncoder.encode(PASSWORD), "김철수", "닉네임B", null));
    }

    @Test
    @DisplayName("5번 연속 실패하면 6번째는 맞는 비밀번호여도 429 AUTH_006, 10분 지나면 다시 로그인된다")
    void lockAndUnlock() throws Exception {
        org.assertj.core.api.Assertions.assertThat(injectedClock).isSameAs(clock);
        failTimes("a@test.com", 5);

        login("a@test.com", PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("AUTH_006"))
                .andExpect(jsonPath("$.message").value("로그인 시도가 너무 많습니다. 잠시 후 다시 시도해 주세요."));

        clock.advance(Duration.ofMinutes(9));
        login("a@test.com", PASSWORD).andExpect(status().isTooManyRequests());

        clock.advance(Duration.ofMinutes(1));
        login("a@test.com", PASSWORD).andExpect(status().isOk());
    }

    @Test
    @DisplayName("로그인에 성공하면 실패 횟수가 초기화된다")
    void successResets() throws Exception {
        failTimes("a@test.com", 4);
        login("a@test.com", PASSWORD).andExpect(status().isOk());

        failTimes("a@test.com", 4); // 다시 4번: 아직 차단 아님
        login("a@test.com", PASSWORD).andExpect(status().isOk());
    }

    @Test
    @DisplayName("다른 이메일은 영향 없음, 대소문자·공백이 달라도 같은 이메일로 센다")
    void perEmailAndNormalized() throws Exception {
        failTimes("A@Test.com", 3);
        failTimes(" a@test.com ", 2);

        login("a@test.com", PASSWORD).andExpect(status().isTooManyRequests());
        login("b@test.com", PASSWORD).andExpect(status().isOk());
    }

    @Test
    @DisplayName("없는 이메일도 똑같이 세서 AUTH_006 (가입 여부가 드러나지 않음)")
    void unknownEmail() throws Exception {
        failTimes("none@test.com", 5);

        login("none@test.com", PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("AUTH_006"));
    }

    private void failTimes(String email, int times) throws Exception {
        for (int i = 0; i < times; i++) {
            login(email, "wrong-password1")
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("AUTH_001"));
        }
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))));
    }
}
