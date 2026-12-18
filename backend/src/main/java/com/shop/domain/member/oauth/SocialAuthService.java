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
 * 소셜 로그인 (구글·카카오).
 * 1. redirectUri 허용 목록 확인 (AUTH_010)
 * 2. 인가 코드 → 토큰 → 사용자 정보 (GoogleOAuthClient·KakaoOAuthClient)
 * 3. 인증된 이메일만 믿는다. 구글은 없으면 AUTH_009, 카카오는 없으면 대신 쓸 주소를 만든다 (kakaoEmail)
 * 4. (provider, 소셜 계정 ID) 회원이 있으면 로그인. 없는데 같은 이메일 회원이 있으면 자동 연결하지 않고 AUTH_008(409)
 * 5. 없으면 해당 provider로 가입 → 일반 로그인과 같은 토큰 발급
 *
 * 외부 호출은 DB 트랜잭션 밖에서 하고, 회원 찾기·가입만 짧은 트랜잭션으로 묶는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SocialAuthService {

    static final String GOOGLE_FALLBACK_NICKNAME = "구글회원";
    static final String KAKAO_FALLBACK_NICKNAME = "카카오회원";

    /** 이메일을 받지 못한 카카오 회원의 이메일 도메인 (실제로 메일이 가지 않는 주소) */
    public static final String KAKAO_EMAIL_DOMAIN = "@kakao.local";

    private final GoogleOAuthProperties googleProperties;
    private final GoogleOAuthClient googleOAuthClient;
    private final KakaoOAuthProperties kakaoProperties;
    private final KakaoOAuthClient kakaoOAuthClient;
    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;
    private final TransactionTemplate transactionTemplate;

    public TokenResponse login(String provider, SocialLoginRequest request) {
        SocialUser user = switch (provider) {
            case "google" -> fetchGoogleUser(request);
            case "kakao" -> fetchKakaoUser(request);
            default -> throw new CustomException(CommonErrorCode.NOT_FOUND);
        };
        Member member = transactionTemplate.execute(status -> findOrCreateMember(user));
        return authService.issueTokens(member, request.rememberMe());
    }

    private SocialUser fetchGoogleUser(SocialLoginRequest request) {
        checkRequest(googleProperties.configured(), googleProperties.allowsRedirectUri(request.redirectUri()));
        GoogleUserInfo user = googleOAuthClient.fetchUser(request.code(), request.redirectUri());
        if (!Boolean.TRUE.equals(user.emailVerified()) || user.email() == null || user.email().isBlank()) {
            throw new CustomException(MemberErrorCode.SOCIAL_EMAIL_NOT_VERIFIED);
        }
        return new SocialUser(AuthProvider.GOOGLE, user.sub(), user.email().strip(),
                SocialNickname.base(user.name(), GOOGLE_FALLBACK_NICKNAME));
    }

    private SocialUser fetchKakaoUser(SocialLoginRequest request) {
        checkRequest(kakaoProperties.configured(), kakaoProperties.allowsRedirectUri(request.redirectUri()));
        KakaoUserInfo user = kakaoOAuthClient.fetchUser(request.code(), request.redirectUri());
        return new SocialUser(AuthProvider.KAKAO, String.valueOf(user.id()), kakaoEmail(user),
                SocialNickname.base(user.nickname(), KAKAO_FALLBACK_NICKNAME));
    }

    /**
     * 카카오 이메일은 비즈 앱만 받을 수 있고 회원이 동의하지 않을 수도 있다.
     * member.email은 필수·UNIQUE라서, 인증된 이메일이 없으면 회원번호로 겹치지 않는 주소를 만든다.
     */
    private static String kakaoEmail(KakaoUserInfo user) {
        String email = user.verifiedEmail();
        return email != null ? email : "kakao_" + user.id() + KAKAO_EMAIL_DOMAIN;
    }

    private static void checkRequest(boolean configured, boolean redirectUriAllowed) {
        if (!configured) {
            throw new CustomException(MemberErrorCode.SOCIAL_NOT_CONFIGURED);
        }
        if (!redirectUriAllowed) {
            throw new CustomException(MemberErrorCode.SOCIAL_INVALID_REDIRECT_URI);
        }
    }

    private Member findOrCreateMember(SocialUser user) {
        return memberRepository.findByProviderAndProviderId(user.provider(), user.providerId())
                .filter(member -> !member.isDeleted())
                .orElseGet(() -> createMember(user));
    }

    private Member createMember(SocialUser user) {
        if (memberRepository.existsByEmail(user.email())) {
            throw new CustomException(MemberErrorCode.SOCIAL_EMAIL_ALREADY_REGISTERED);
        }
        String nickname = SocialNickname.unique(user.name(), memberRepository::existsByNickname);
        Member member = memberRepository.save(Member.createSocialUser(
                user.email(), passwordEncoder.encode(UUID.randomUUID().toString()), user.name(), nickname,
                user.provider(), user.providerId()));
        log.info("[소셜 로그인] 새 회원 가입: provider={}, memberId={}", user.provider(), member.getId());
        return member;
    }

    /** 가입·로그인에 쓰는 소셜 계정 정보 (name은 닉네임 규칙에 맞게 다듬은 값) */
    private record SocialUser(AuthProvider provider, String providerId, String email, String name) {
    }
}
