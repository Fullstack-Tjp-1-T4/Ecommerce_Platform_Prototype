package com.shop.domain.member.service;

import com.shop.domain.member.dto.LoginRequest;
import com.shop.domain.member.dto.SignupRequest;
import com.shop.domain.member.dto.SignupResponse;
import com.shop.domain.member.dto.TokenResponse;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.exception.MemberErrorCode;
import com.shop.domain.member.loginattempt.LoginAttemptService;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.global.exception.CustomException;
import com.shop.global.jwt.JwtProvider;
import com.shop.global.jwt.TokenStore;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원가입·로그인·토큰 재발급·로그아웃 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuthService {

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtProvider jwtProvider;
    private final TokenStore tokenStore;
    private final LoginAttemptService loginAttemptService;

    @Transactional
    public SignupResponse signup(SignupRequest request) {
        if (memberRepository.existsByEmail(request.email())) {
            throw new CustomException(MemberErrorCode.DUPLICATE_EMAIL);
        }
        if (memberRepository.existsByNickname(request.nickname())) {
            throw new CustomException(MemberErrorCode.DUPLICATE_NICKNAME);
        }
        Member member = Member.createUser(
                request.email(),
                passwordEncoder.encode(request.password()),
                request.name(),
                request.nickname(),
                request.phone());
        return new SignupResponse(memberRepository.save(member).getId());
    }

    /**
     * 이메일이 없어도, 비밀번호가 틀려도, 탈퇴 회원이어도 같은 AUTH_001로 응답한다 (계정 존재 여부 노출 방지).
     * 같은 이메일+IP로 연속 실패가 쌓이면 AUTH_006(429)으로 잠시 막는다. (LoginAttemptService)
     * @param clientIp 요청한 클라이언트 IP (request.getRemoteAddr())
     */
    public TokenResponse login(LoginRequest request, String clientIp) {
        loginAttemptService.checkNotLocked(request.email(), clientIp);
        Member member = memberRepository.findByEmail(request.email())
                .filter(m -> !m.isDeleted())
                .filter(m -> passwordEncoder.matches(request.password(), m.getPassword()))
                .orElse(null);
        if (member == null) {
            loginAttemptService.recordFailure(request.email(), clientIp);
            throw new CustomException(MemberErrorCode.LOGIN_FAILED);
        }
        loginAttemptService.reset(request.email(), clientIp);
        return issueTokens(member, request.rememberMe());
    }

    /**
     * Refresh Token으로 Access·Refresh 둘 다 새로 발급 (기존 Refresh Token은 더 이상 못 씀).
     * 처음 로그인 때의 "로그인 상태 유지" 여부(토큰의 rem)를 그대로 이어서 같은 기간으로 발급한다.
     */
    public TokenResponse reissue(String refreshToken) {
        Claims claims = jwtProvider.parseRefreshToken(refreshToken);
        Long memberId = jwtProvider.getMemberId(claims);

        String saved = tokenStore.findRefreshToken(memberId)
                .orElseThrow(() -> new CustomException(MemberErrorCode.INVALID_TOKEN));
        if (!saved.equals(refreshToken)) { // 이미 사용했거나 로그아웃된 토큰
            throw new CustomException(MemberErrorCode.INVALID_TOKEN);
        }

        Member member = memberRepository.findById(memberId)
                .filter(m -> !m.isDeleted())
                .orElseThrow(() -> new CustomException(MemberErrorCode.INVALID_TOKEN));
        return issueTokens(member, jwtProvider.isRememberMe(claims));
    }

    /** Refresh Token 삭제 + 현재 Access Token을 남은 시간 동안 블랙리스트에 등록 */
    public void logout(Long memberId, String accessToken) {
        tokenStore.deleteRefreshToken(memberId);
        if (accessToken != null) {
            Claims claims = jwtProvider.parseAccessToken(accessToken);
            tokenStore.addToBlacklist(accessToken, jwtProvider.getRemainingValidity(claims));
        }
    }

    /** Access·Refresh Token 발급 (일반 로그인·소셜 로그인 공통) */
    /** 로그인 상태 유지 안 함으로 발급 */
    public TokenResponse issueTokens(Member member) {
        return issueTokens(member, false);
    }

    /** Access·Refresh 발급. rememberMe면 Refresh Token을 유지 기간(기본 7일)으로, 아니면 기본 기간(기본 30분)으로 */
    public TokenResponse issueTokens(Member member, boolean rememberMe) {
        String accessToken = jwtProvider.createAccessToken(member.getId(), member.getRole());
        String refreshToken = jwtProvider.createRefreshToken(member.getId(), rememberMe);
        tokenStore.saveRefreshToken(member.getId(), refreshToken, jwtProvider.getRefreshTokenValidity(rememberMe));

        long accessTokenExpiresIn = jwtProvider.parseAccessToken(accessToken).getExpiration().getTime();
        long refreshTokenExpiresIn = jwtProvider.parseRefreshToken(refreshToken).getExpiration().getTime();
        return TokenResponse.of(accessToken, refreshToken, accessTokenExpiresIn, refreshTokenExpiresIn);
    }
}
