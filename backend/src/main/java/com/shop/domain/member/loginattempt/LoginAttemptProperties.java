package com.shop.domain.member.loginattempt;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml의 app.login-attempt.*
 * @param maxFailures 이 횟수만큼 연속 실패하면 차단 (기본 5)
 * @param lockDuration 차단 시간. 마지막 실패로부터 계산 (기본 10분)
 */
@ConfigurationProperties(prefix = "app.login-attempt")
public record LoginAttemptProperties(int maxFailures, Duration lockDuration) {
}
