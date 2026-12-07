package com.shop.domain.member.loginattempt;

import com.shop.domain.member.exception.MemberErrorCode;
import com.shop.global.exception.CustomException;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 로그인 시도 제한. 같은 이메일로 maxFailures번 연속 실패하면 lockDuration 동안 AUTH_006(429).
 * - 이메일은 앞뒤 공백을 빼고 소문자로 바꿔서 센다 (A@Test.com과 a@test.com은 같은 이메일)
 * - 없는 이메일도 똑같이 센다 (가입 여부가 드러나지 않게)
 * - 로그인에 성공하면 초기화
 * - 차단 중에는 비밀번호를 확인하지 않고, 실패 횟수도 늘리지 않는다 (차단 시간이 계속 늘어나지 않게)
 */
@Service
@RequiredArgsConstructor
public class LoginAttemptService {

    private final LoginAttemptStore store;
    private final LoginAttemptProperties properties;

    /** 차단 중이면 AUTH_006 */
    public void checkNotLocked(String email) {
        if (store.getFailureCount(normalize(email)) >= properties.maxFailures()) {
            throw new CustomException(MemberErrorCode.TOO_MANY_LOGIN_ATTEMPTS);
        }
    }

    public void recordFailure(String email) {
        store.recordFailure(normalize(email), properties.lockDuration());
    }

    public void reset(String email) {
        store.reset(normalize(email));
    }

    static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
