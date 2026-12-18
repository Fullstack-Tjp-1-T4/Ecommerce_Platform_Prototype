package com.shop.domain.member.loginattempt;

import com.shop.domain.member.exception.MemberErrorCode;
import com.shop.global.exception.CustomException;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 로그인 시도 제한. 같은 "이메일 + 클라이언트 IP"로 maxFailures번 연속 실패하면 lockDuration 동안 AUTH_006(429).
 * - 이메일만 기준으로 하면 다른 사람이 일부러 틀려서 특정 회원을 막을 수 있으므로 IP와 묶어서 센다.
 *   (다른 IP에서는 같은 이메일로 계속 로그인할 수 있다)
 * - 이메일은 앞뒤 공백을 빼고 소문자로 바꿔서 센다 (A@Test.com과 a@test.com은 같은 이메일)
 * - 없는 이메일도 똑같이 센다 (가입 여부가 드러나지 않게)
 * - 로그인에 성공하면 그 이메일+IP 기록을 초기화
 * - 차단 중에는 비밀번호를 확인하지 않고, 실패 횟수도 늘리지 않는다 (차단 시간이 계속 늘어나지 않게)
 *
 * clientIp는 컨트롤러에서 request.getRemoteAddr()로 받는다. 코드에서 X-Forwarded-For를 직접 읽지 않는다 (클라이언트가 마음대로 넣을 수 있음).
 * 운영(prod)은 Caddy 뒤라 server.forward-headers-strategy=native: Tomcat이 내부 주소(127.x 등)에서 온 요청의
 * X-Forwarded-For만 믿고 getRemoteAddr()를 실제 접속 IP로 바꾼다. (Caddy는 클라이언트가 보낸 X-Forwarded-For를 버리고 다시 쓴다)
 */
@Service
@RequiredArgsConstructor
public class LoginAttemptService {

    private final LoginAttemptStore store;
    private final LoginAttemptProperties properties;

    /** 차단 중이면 AUTH_006 */
    public void checkNotLocked(String email, String clientIp) {
        if (store.getFailureCount(key(email, clientIp)) >= properties.maxFailures()) {
            throw new CustomException(MemberErrorCode.TOO_MANY_LOGIN_ATTEMPTS);
        }
    }

    public void recordFailure(String email, String clientIp) {
        store.recordFailure(key(email, clientIp), properties.lockDuration());
    }

    public void reset(String email, String clientIp) {
        store.reset(key(email, clientIp));
    }

    /** 저장소 키: "소문자 이메일|IP" */
    static String key(String email, String clientIp) {
        String normalizedEmail = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        String ip = clientIp == null ? "unknown" : clientIp;
        return normalizedEmail + "|" + ip;
    }
}
