package com.shop.domain.member.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.shop.domain.member.dto.LoginRequest;
import com.shop.domain.member.dto.SignupRequest;
import com.shop.domain.member.dto.TokenResponse;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.entity.Role;
import com.shop.domain.member.exception.MemberErrorCode;
import com.shop.domain.member.loginattempt.LoginAttemptService;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.global.exception.CustomException;
import com.shop.global.exception.ErrorCode;
import com.shop.global.jwt.JwtProvider;
import com.shop.global.jwt.TokenStore;
import io.jsonwebtoken.Claims;
import java.time.Duration;
import java.util.Date;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/** AuthService 단위 테스트 (DB·Spring 없이 Mockito로만) */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String IP = "203.0.113.10";

    @Mock
    MemberRepository memberRepository;

    @Mock
    PasswordEncoder passwordEncoder;

    @Mock
    JwtProvider jwtProvider;

    @Mock
    TokenStore tokenStore;

    @Mock
    LoginAttemptService loginAttemptService;

    @InjectMocks
    AuthService authService;

    @Nested
    @DisplayName("회원가입")
    class Signup {

        private final SignupRequest request =
                new SignupRequest("a@test.com", "password123", "홍길동", "닉네임A", null);

        @Test
        @DisplayName("이메일이 이미 있으면 MEMBER_001, 저장하지 않는다")
        void duplicateEmail() {
            given(memberRepository.existsByEmail("a@test.com")).willReturn(true);

            assertErrorCode(() -> authService.signup(request), MemberErrorCode.DUPLICATE_EMAIL);
            verify(memberRepository, never()).save(any());
        }

        @Test
        @DisplayName("닉네임이 이미 있으면 MEMBER_003")
        void duplicateNickname() {
            given(memberRepository.existsByNickname("닉네임A")).willReturn(true);

            assertErrorCode(() -> authService.signup(request), MemberErrorCode.DUPLICATE_NICKNAME);
            verify(memberRepository, never()).save(any());
        }

        @Test
        @DisplayName("비밀번호는 암호화해서 USER로 저장한다")
        void success() {
            given(passwordEncoder.encode("password123")).willReturn("ENCODED");
            given(memberRepository.save(any(Member.class))).willAnswer(invocation -> {
                Member saved = invocation.getArgument(0);
                ReflectionTestUtils.setField(saved, "id", 1L);
                return saved;
            });

            assertThat(authService.signup(request).memberId()).isEqualTo(1L);

            ArgumentCaptor<Member> captor = ArgumentCaptor.forClass(Member.class);
            verify(memberRepository).save(captor.capture());
            assertThat(captor.getValue().getPassword()).isEqualTo("ENCODED");
            assertThat(captor.getValue().getRole()).isEqualTo(Role.USER);
        }
    }

    @Nested
    @DisplayName("로그인")
    class Login {

        @Test
        @DisplayName("비밀번호가 틀리면 AUTH_001")
        void wrongPassword() {
            Member member = member(1L);
            given(memberRepository.findByEmail("a@test.com")).willReturn(Optional.of(member));
            given(passwordEncoder.matches("wrong", "ENCODED")).willReturn(false);

            assertErrorCode(() -> authService.login(new LoginRequest("a@test.com", "wrong"), IP),
                    MemberErrorCode.LOGIN_FAILED);
            verify(loginAttemptService).recordFailure("a@test.com", IP);
            verify(loginAttemptService, never()).reset(anyString(), anyString());
        }

        @Test
        @DisplayName("차단 중이면 AUTH_006, 회원 조회·비밀번호 확인을 하지 않는다")
        void locked() {
            willThrow(new CustomException(MemberErrorCode.TOO_MANY_LOGIN_ATTEMPTS))
                    .given(loginAttemptService).checkNotLocked("a@test.com", IP);

            assertErrorCode(() -> authService.login(new LoginRequest("a@test.com", "password123"), IP),
                    MemberErrorCode.TOO_MANY_LOGIN_ATTEMPTS);
            verify(memberRepository, never()).findByEmail(anyString());
            verify(loginAttemptService, never()).recordFailure(anyString(), anyString());
        }

        @Test
        @DisplayName("탈퇴 회원은 비밀번호가 맞아도 AUTH_001, 토큰을 만들지 않는다")
        void withdrawnMember() {
            Member member = member(1L);
            member.withdraw();
            given(memberRepository.findByEmail("a@test.com")).willReturn(Optional.of(member));

            assertErrorCode(() -> authService.login(new LoginRequest("a@test.com", "password123"), IP),
                    MemberErrorCode.LOGIN_FAILED);
            verify(jwtProvider, never()).createAccessToken(anyLong(), any());
        }

        @Test
        @DisplayName("성공하면 Refresh Token을 저장하고 토큰을 돌려준다")
        void success() {
            Member member = member(1L);
            given(memberRepository.findByEmail("a@test.com")).willReturn(Optional.of(member));
            given(passwordEncoder.matches("password123", "ENCODED")).willReturn(true);
            stubIssueTokens("new-access", "new-refresh");

            TokenResponse response = authService.login(new LoginRequest("a@test.com", "password123"), IP);

            assertThat(response.accessToken()).isEqualTo("new-access");
            assertThat(response.refreshToken()).isEqualTo("new-refresh");
            verify(tokenStore).saveRefreshToken(1L, "new-refresh", Duration.ofMinutes(30));
            verify(loginAttemptService).reset("a@test.com", IP);
        }
    }

    @Nested
    @DisplayName("재발급")
    class Reissue {

        @Test
        @DisplayName("저장된 Refresh Token과 다르면(이미 사용) AUTH_003, 새 토큰을 만들지 않는다")
        void reusedToken() {
            stubRefreshClaims("old-refresh", 1L);
            given(tokenStore.findRefreshToken(1L)).willReturn(Optional.of("newer-refresh"));

            assertErrorCode(() -> authService.reissue("old-refresh"), MemberErrorCode.INVALID_TOKEN);
            verify(tokenStore, never()).saveRefreshToken(anyLong(), anyString(), any());
        }

        @Test
        @DisplayName("저장된 Refresh Token이 없으면(로그아웃) AUTH_003")
        void loggedOut() {
            stubRefreshClaims("old-refresh", 1L);
            given(tokenStore.findRefreshToken(1L)).willReturn(Optional.empty());

            assertErrorCode(() -> authService.reissue("old-refresh"), MemberErrorCode.INVALID_TOKEN);
        }

        @Test
        @DisplayName("탈퇴 회원이면 AUTH_003")
        void withdrawnMember() {
            stubRefreshClaims("refresh", 1L);
            given(tokenStore.findRefreshToken(1L)).willReturn(Optional.of("refresh"));
            Member member = member(1L);
            member.withdraw();
            given(memberRepository.findById(1L)).willReturn(Optional.of(member));

            assertErrorCode(() -> authService.reissue("refresh"), MemberErrorCode.INVALID_TOKEN);
            verify(tokenStore, never()).saveRefreshToken(anyLong(), anyString(), any());
        }

        @Test
        @DisplayName("성공하면 새 Refresh Token으로 바꿔 저장한다 (rotation)")
        void rotation() {
            stubRefreshClaims("old-refresh", 1L);
            given(tokenStore.findRefreshToken(1L)).willReturn(Optional.of("old-refresh"));
            given(memberRepository.findById(1L)).willReturn(Optional.of(member(1L)));
            stubIssueTokens("new-access", "new-refresh");

            TokenResponse response = authService.reissue("old-refresh");

            assertThat(response.refreshToken()).isEqualTo("new-refresh");
            verify(tokenStore).saveRefreshToken(1L, "new-refresh", Duration.ofMinutes(30));
        }
    }

    @Nested
    @DisplayName("로그아웃")
    class Logout {

        @Test
        @DisplayName("Refresh Token을 지우고 Access Token을 남은 시간만큼 블랙리스트에 넣는다")
        void success() {
            Claims claims = mock(Claims.class);
            given(jwtProvider.parseAccessToken("access")).willReturn(claims);
            given(jwtProvider.getRemainingValidity(claims)).willReturn(Duration.ofMinutes(10));

            authService.logout(1L, "access");

            verify(tokenStore).deleteRefreshToken(1L);
            verify(tokenStore).addToBlacklist("access", Duration.ofMinutes(10));
        }

        @Test
        @DisplayName("Access Token이 없으면 Refresh Token만 지운다")
        void withoutAccessToken() {
            authService.logout(1L, null);

            verify(tokenStore).deleteRefreshToken(1L);
            verify(tokenStore, never()).addToBlacklist(anyString(), any());
        }
    }

    // ===== 도우미 =====

    private static Member member(Long id) {
        Member member = Member.createUser("a@test.com", "ENCODED", "홍길동", "닉네임A", null);
        ReflectionTestUtils.setField(member, "id", id);
        return member;
    }

    private void stubRefreshClaims(String refreshToken, Long memberId) {
        Claims claims = mock(Claims.class);
        given(jwtProvider.parseRefreshToken(refreshToken)).willReturn(claims);
        given(jwtProvider.getMemberId(claims)).willReturn(memberId);
    }

    private void stubIssueTokens(String accessToken, String refreshToken) {
        given(jwtProvider.createAccessToken(1L, Role.USER)).willReturn(accessToken);
        given(jwtProvider.createRefreshToken(1L, false)).willReturn(refreshToken);
        given(jwtProvider.getRefreshTokenValidity(false)).willReturn(Duration.ofMinutes(30));
        Claims accessClaims = mock(Claims.class);
        given(accessClaims.getExpiration()).willReturn(new Date(1_000L));
        given(jwtProvider.parseAccessToken(accessToken)).willReturn(accessClaims);
        Claims newRefreshClaims = mock(Claims.class);
        given(newRefreshClaims.getExpiration()).willReturn(new Date(2_000L));
        given(jwtProvider.parseRefreshToken(refreshToken)).willReturn(newRefreshClaims);
    }

    static void assertErrorCode(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(CustomException.class)
                .extracting(e -> ((CustomException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
