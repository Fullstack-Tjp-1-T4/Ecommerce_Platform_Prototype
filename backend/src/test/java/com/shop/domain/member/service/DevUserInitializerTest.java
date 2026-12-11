package com.shop.domain.member.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.shop.domain.member.entity.Member;
import com.shop.domain.member.entity.Role;
import com.shop.domain.member.repository.MemberRepository;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/** 로컬 시연용 회원 자동 생성 (dev 프로필 전용) */
@ExtendWith(MockitoExtension.class)
class DevUserInitializerTest {

    @Mock
    MemberRepository memberRepository;

    @Mock
    PasswordEncoder passwordEncoder;

    @InjectMocks
    DevUserInitializer initializer;

    @Test
    @DisplayName("DEV_USER_PASSWORD가 없으면 아무것도 만들지 않는다")
    void noPassword() {
        run("");

        verify(memberRepository, never()).save(any());
    }

    @Test
    @DisplayName("비밀번호가 회원 규칙에 맞지 않으면 만들지 않는다")
    void invalidPassword() {
        run("onlyletters");

        verify(memberRepository, never()).save(any());
    }

    @Test
    @DisplayName("user1~3 중 없는 회원만 USER로 만든다 (비밀번호는 암호화)")
    void createMissingOnly() {
        given(passwordEncoder.encode("demoPass123")).willReturn("ENCODED");
        given(memberRepository.existsByEmail("user1@test.com")).willReturn(true);

        run("demoPass123");

        ArgumentCaptor<Member> captor = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository, times(2)).save(captor.capture());
        List<Member> saved = captor.getAllValues();
        assertThat(saved).extracting(Member::getEmail).containsExactly("user2@test.com", "user3@test.com");
        assertThat(saved).extracting(Member::getNickname).containsExactly("테스트회원2", "테스트회원3");
        assertThat(saved).allSatisfy(member -> {
            assertThat(member.getPassword()).isEqualTo("ENCODED");
            assertThat(member.getRole()).isEqualTo(Role.USER);
        });
    }

    @Test
    @DisplayName("닉네임이 이미 쓰이고 있으면 그 회원은 건너뛴다")
    void nicknameTaken() {
        given(passwordEncoder.encode("demoPass123")).willReturn("ENCODED");
        given(memberRepository.existsByNickname("테스트회원1")).willReturn(true);

        run("demoPass123");

        verify(memberRepository, times(2)).save(any());
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("시작 로그의 이메일은 가린다 (u***@test.com)")
    void startLogMasksEmail(CapturedOutput output) {
        given(passwordEncoder.encode("demoPass123")).willReturn("ENCODED");

        run("demoPass123");

        assertThat(output.getOut()).contains("[DevUserInitializer] 시연용 회원을 만들었습니다: u***@test.com")
                .doesNotContain("user1@test.com", "user2@test.com", "user3@test.com");
    }

    private void run(String password) {
        ReflectionTestUtils.setField(initializer, "password", password);
        initializer.run(new DefaultApplicationArguments());
    }

    @Nested
    @DisplayName("프로필 조건")
    class Profiles {

        @Test
        @DisplayName("dev에서만 등록, 기본·test·prod·dev+test·dev+prod에서는 등록되지 않음")
        void onlyDev() {
            runner("dev").run(context -> assertThat(context).hasSingleBean(DevUserInitializer.class));

            for (String[] profiles : new String[][] {{}, {"test"}, {"prod"}, {"dev", "test"}, {"dev", "prod"}}) {
                runner(profiles).run(context ->
                        assertThat(context).as(String.join(",", profiles)).doesNotHaveBean(DevUserInitializer.class));
            }
        }

        private ApplicationContextRunner runner(String... profiles) {
            return new ApplicationContextRunner()
                    .withInitializer(context -> context.getEnvironment().setActiveProfiles(profiles))
                    .withBean(MemberRepository.class, () -> mock(MemberRepository.class))
                    .withBean(PasswordEncoder.class, () -> mock(PasswordEncoder.class))
                    .withUserConfiguration(InitializerConfig.class);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @Import(DevUserInitializer.class)
    static class InitializerConfig {
    }
}
