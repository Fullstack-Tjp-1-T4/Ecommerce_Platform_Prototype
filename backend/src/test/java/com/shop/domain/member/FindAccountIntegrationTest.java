package com.shop.domain.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.member.entity.AuthProvider;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 계정 찾기 POST /api/auth/find-account: 가입 방법만, 없음은 MEMBER_002, IP당 첫 요청부터 10분 10회 (AUTH_013) */
@SpringBootTest(properties = {"app.find-account.max-requests=10", "app.find-account.window=10m"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(FindAccountIntegrationTest.ClockConfig.class)
@ExtendWith(OutputCaptureExtension.class)
class FindAccountIntegrationTest {

    private static final String IP = "203.0.113.10";

    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(Instant.parse("2026-12-18T00:00:00Z"));
        }
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    MutableClock clock;

    @BeforeEach
    void setUp() {
        memberRepository.deleteAllInBatch();
        clock.advance(Duration.ofDays(1)); // 이전 테스트의 횟수 기록이 만료되게
        memberRepository.save(Member.createUser("findme-local@test.com", "{noop}x", "홍길동", "로컬닉", "010-1234-5678"));
        memberRepository.save(Member.createSocialUser("findme-google@test.com", "{noop}x", "김구글", "구글닉",
                AuthProvider.GOOGLE, "g-1"));
        memberRepository.save(Member.createSocialUser("findme-kakao@test.com", "{noop}x", "이카카오", "카카오닉",
                AuthProvider.KAKAO, "k-1"));
        memberRepository.save(Member.createSocialUser("kakao_123@kakao.local", "{noop}x", "카카오임시", "임시닉",
                AuthProvider.KAKAO, "k-2"));
        Member withdrawn = Member.createUser("findme-gone@test.com", "{noop}x", "탈퇴자", "탈퇴닉", null);
        memberRepository.save(withdrawn);
        withdrawn.withdraw();
        memberRepository.save(withdrawn);
    }

    @Test
    @DisplayName("가입 방법 3종: LOCAL·GOOGLE·KAKAO, 로그인 없이 호출")
    void providers() throws Exception {
        find("findme-local@test.com").andExpect(status().isOk()).andExpect(jsonPath("$.data.provider").value("LOCAL"));
        find("findme-google@test.com").andExpect(status().isOk()).andExpect(jsonPath("$.data.provider").value("GOOGLE"));
        find("findme-kakao@test.com").andExpect(status().isOk()).andExpect(jsonPath("$.data.provider").value("KAKAO"));
        find("  findme-local@test.com  ").andExpect(status().isOk()); // 앞뒤 공백은 지움
    }

    @Test
    @DisplayName("응답 data에는 provider 하나만 (이름·닉네임·전화·가입일·id 없음)")
    void onlyProvider() throws Exception {
        String body = find("findme-local@test.com").andReturn().getResponse().getContentAsString();
        JsonNode data = objectMapper.readTree(body).get("data");
        assertThat(data.size()).isEqualTo(1);
        assertThat(data.fieldNames()).toIterable().containsExactly("provider");
        assertThat(body).doesNotContain("홍길동", "로컬닉", "010-1234-5678", "memberId", "createdAt");
    }

    @Test
    @DisplayName("없는 이메일·탈퇴 회원·탈퇴 처리 이메일·카카오 임시 이메일은 모두 같은 404 MEMBER_002")
    void notFound() throws Exception {
        String expected = null;
        for (String email : List.of("nobody@test.com", "findme-gone@test.com",
                memberRepository.findAll().stream().filter(Member::isDeleted).findFirst().orElseThrow().getEmail(),
                "kakao_123@kakao.local")) {
            String body = find(email)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("MEMBER_002"))
                    .andExpect(jsonPath("$.data").doesNotExist())
                    .andReturn().getResponse().getContentAsString();
            if (expected == null) {
                expected = body;
            }
            assertThat(body).as(email).isEqualTo(expected); // 응답이 완전히 같아 구분할 수 없다
        }
    }

    @Test
    @DisplayName("이메일 형식 오류는 400 COMMON_001")
    void invalidEmail() throws Exception {
        find("not-an-email").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_001"));
    }

    @Test
    @DisplayName("같은 IP 10번까지 되고 11번째 429 AUTH_013, 다른 IP는 영향 없음")
    void rateLimit() throws Exception {
        for (int i = 0; i < 10; i++) {
            find(i % 2 == 0 ? "findme-local@test.com" : "nobody@test.com", IP).andExpect(status().is(i % 2 == 0 ? 200 : 404));
        }
        find("findme-local@test.com", IP)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("AUTH_013"))
                .andExpect(jsonPath("$.message").value("요청이 너무 많아요. 잠시 후 다시 시도해 주세요."));
        find("findme-local@test.com", "198.51.100.20").andExpect(status().isOk());
    }

    @Test
    @DisplayName("기간은 첫 요청부터 10분 고정, 막힌 요청은 세지 않아 10분이 지나면 다시 된다")
    void fixedWindowAndBlockedNotCounted() throws Exception {
        for (int i = 0; i < 10; i++) {
            find("findme-local@test.com", IP).andExpect(status().isOk());
            clock.advance(Duration.ofSeconds(30)); // 마지막 요청 때 첫 요청으로부터 4분 30초
        }
        for (int i = 0; i < 5; i++) { // 막힌 동안 계속 요청 (세지 않음, 기간도 늘지 않음)
            find("findme-local@test.com", IP).andExpect(status().isTooManyRequests());
            clock.advance(Duration.ofMinutes(1));
        }
        // 첫 요청으로부터 10분 지남
        find("findme-local@test.com", IP).andExpect(status().isOk());
    }

    @Test
    @DisplayName("로그에는 이메일이 가려져 남는다")
    void emailMaskedInLogs(CapturedOutput output) throws Exception {
        find("findme-local@test.com").andExpect(status().isOk());
        find("nobody-secret@test.com").andExpect(status().isNotFound());
        find("bad email@test.com").andExpect(status().isBadRequest());
        assertThat(output.getAll()).doesNotContain("findme-local@test.com", "nobody-secret@test.com", "email@test.com");
    }

    private ResultActions find(String email) throws Exception {
        return find(email, "192.0.2." + (int) (Math.random() * 200 + 1)); // 테스트끼리 횟수가 섞이지 않게
    }

    private ResultActions find(String email, String ip) throws Exception {
        return mockMvc.perform(post("/api/auth/find-account")
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email))));
    }
}
