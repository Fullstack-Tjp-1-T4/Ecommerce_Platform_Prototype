package com.shop.domain.member.service;

import com.shop.domain.member.dto.FindAccountResponse;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.exception.MemberErrorCode;
import com.shop.domain.member.loginattempt.LoginAttemptStore;
import com.shop.domain.member.oauth.SocialAuthService;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.global.exception.CustomException;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 계정 찾기: 이메일로 가입 방법(LOCAL·GOOGLE·KAKAO)만 알려 준다.
 * - 없는 이메일·탈퇴 회원·카카오 임시 이메일(@kakao.local)은 모두 같은 MEMBER_002(404)
 * - 같은 클라이언트 IP에서 첫 요청부터 window 동안 maxRequests번까지. 넘으면 AUTH_013(429)이고, 막힌 요청은 세지 않는다
 *   (로그인 실패 저장소 LoginAttemptStore를 함께 쓰고, 키 앞에 "FIND_ACCOUNT#"를 붙여 로그인 기록과 섞이지 않게 한다)
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FindAccountService {

    static final String KEY_PREFIX = "FIND_ACCOUNT#";

    private final MemberRepository memberRepository;
    private final LoginAttemptStore attemptStore;
    private final FindAccountProperties properties;

    public FindAccountResponse findAccount(String email, String clientIp) {
        String key = KEY_PREFIX + (clientIp == null ? "unknown" : clientIp);
        if (attemptStore.getFailureCount(key) >= properties.maxRequests()) {
            throw new CustomException(MemberErrorCode.TOO_MANY_FIND_ACCOUNT_REQUESTS);
        }
        attemptStore.incrementWithinWindow(key, properties.window());

        String normalized = email == null ? "" : email.strip();
        return memberRepository.findByEmail(normalized)
                .filter(FindAccountService::isFindable)
                .map(member -> new FindAccountResponse(member.getProvider()))
                .orElseThrow(() -> new CustomException(MemberErrorCode.MEMBER_NOT_FOUND));
    }

    /** 탈퇴 회원과 실제 이메일이 아닌 계정(카카오 임시·탈퇴 처리 이메일)은 "없음" */
    private static boolean isFindable(Member member) {
        String lower = member.getEmail().toLowerCase(Locale.ROOT);
        return !member.isDeleted()
                && !lower.endsWith(SocialAuthService.KAKAO_EMAIL_DOMAIN)
                && !lower.endsWith(Member.WITHDRAWN_EMAIL_DOMAIN);
    }
}
