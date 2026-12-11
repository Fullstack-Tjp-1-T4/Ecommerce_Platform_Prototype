package com.shop.domain.member.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.shop.domain.member.entity.Role;
import com.shop.domain.member.repository.MemberRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/** 관리자 자동 생성 시작 로그에 관리자 이메일이 그대로 남지 않는다 */
@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class AdminInitializerLogTest {

    @Mock
    MemberRepository memberRepository;

    @Mock
    PasswordEncoder passwordEncoder;

    @InjectMocks
    AdminInitializer initializer;

    @Test
    @DisplayName("관리자를 만들면 로그에 가린 이메일(a***@shop.com)만 남는다")
    void createdLogMasksEmail(CapturedOutput output) {
        given(memberRepository.existsByRole(Role.ADMIN)).willReturn(false);
        given(memberRepository.existsByEmail("admin@shop.com")).willReturn(false);
        given(passwordEncoder.encode("adminPass123")).willReturn("ENCODED");

        run("admin@shop.com", "adminPass123");

        assertThat(output.getOut()).contains("[AdminInitializer] 관리자 계정을 만들었습니다: a***@shop.com")
                .doesNotContain("admin@shop.com");
    }

    @Test
    @DisplayName("이미 일반 회원인 이메일이라 건너뛸 때도 가린 이메일만 남는다")
    void skippedLogMasksEmail(CapturedOutput output) {
        given(memberRepository.existsByRole(Role.ADMIN)).willReturn(false);
        given(memberRepository.existsByEmail("admin@shop.com")).willReturn(true);

        run("admin@shop.com", "adminPass123");

        assertThat(output.getOut()).contains("[AdminInitializer] a***@shop.com 는 이미 일반 회원으로 가입되어 있어")
                .doesNotContain("admin@shop.com");
    }

    private void run(String email, String password) {
        ReflectionTestUtils.setField(initializer, "adminEmail", email);
        ReflectionTestUtils.setField(initializer, "adminPassword", password);
        initializer.run(new DefaultApplicationArguments());
    }
}
