package com.shop.domain.member.oauth;

import com.shop.domain.member.dto.SocialLoginRequest;
import com.shop.domain.member.dto.TokenResponse;
import com.shop.domain.member.entity.AuthProvider;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.exception.MemberErrorCode;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.member.service.AuthService;
import com.shop.global.exception.CommonErrorCode;
import com.shop.global.exception.CustomException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 소셜 로그인 (지금은 구글만, 카카오는 AUTH_007).
 * 1. redirectUri 허용 목록 확인 (AUTH_010)
 * 2. 인가 코드 → 구글 토큰 → 사용자 정보 (GoogleOAuthClient)
 * 3. email_verified가 true인 이메일만 믿는다 (AUTH_009)
 * 4. (GOOGLE, sub) 회원이 있으면 로그인. 없는데 같은 이메일 회원이 있으면 자동 연결하지 않고 AUTH_008(409)
 * 5. 없으면 provider=GOOGLE로 가입 → 일반 로그인과 같은 토큰 발급
 *
 * 외부 호출은 DB 트랜잭션 밖에서 하고, 회원 찾기·가입만 짧은 트랜잭션으로 묶는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SocialAuthService {

    static final String GOOGLE_FALLBACK_NICKNAME = "구글회원";

    private final GoogleOAuthProperties googleProperties;
    private final GoogleOAuthClient googleOAuthClient;
    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;
    private final TransactionTemplate transactionTemplate;

    public TokenResponse login(String provider, SocialLoginRequest request) {
        if ("kakao".equals(provider)) {
            throw new CustomException(MemberErrorCode.SOCIAL_NOT_CONFIGURED);
        }
        if (!"google".equals(provider)) {
            throw new CustomException(CommonErrorCode.NOT_FOUND);
        }
        if (!googleProperties.configured()) {
            throw new CustomException(MemberErrorCode.SOCIAL_NOT_CONFIGURED);
        }
        if (!googleProperties.allowsRedirectUri(request.redirectUri())) {
            throw new CustomException(MemberErrorCode.SOCIAL_INVALID_REDIRECT_URI);
        }

        GoogleUserInfo user = googleOAuthClient.fetchUser(request.code(), request.redirectUri());
        if (!Boolean.TRUE.equals(user.emailVerified()) || user.email() == null || user.email().isBlank()) {
            throw new CustomException(MemberErrorCode.SOCIAL_EMAIL_NOT_VERIFIED);
        }

        Member member = transactionTemplate.execute(status -> findOrCreateGoogleMember(user));
        return authService.issueTokens(member);
    }

    private Member findOrCreateGoogleMember(GoogleUserInfo user) {
        return memberRepository.findByProviderAndProviderId(AuthProvider.GOOGLE, user.sub())
                .filter(member -> !member.isDeleted())
                .orElseGet(() -> createGoogleMember(user));
    }

    private Member createGoogleMember(GoogleUserInfo user) {
        String email = user.email().strip();
        if (memberRepository.existsByEmail(email)) {
            throw new CustomException(MemberErrorCode.SOCIAL_EMAIL_ALREADY_REGISTERED);
        }
        String base = SocialNickname.base(user.name(), GOOGLE_FALLBACK_NICKNAME);
        String nickname = SocialNickname.unique(base, memberRepository::existsByNickname);
        Member member = memberRepository.save(Member.createSocialUser(
                email, passwordEncoder.encode(UUID.randomUUID().toString()), base, nickname,
                AuthProvider.GOOGLE, user.sub()));
        log.info("[구글 로그인] 새 회원 가입: memberId={}", member.getId());
        return member;
    }
}
