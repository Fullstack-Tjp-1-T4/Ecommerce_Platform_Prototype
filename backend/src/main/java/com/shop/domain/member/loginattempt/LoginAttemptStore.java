package com.shop.domain.member.loginattempt;

import java.time.Duration;

/**
 * 로그인 실패 횟수 저장소. key는 소문자로 정규화한 이메일.
 * app.token-store=memory(기본) → InMemoryLoginAttemptStore, redis → RedisLoginAttemptStore
 * (토큰 저장소와 같은 설정값으로 함께 바뀐다)
 */
public interface LoginAttemptStore {

    /** 실패 1회 기록 후 현재 실패 횟수를 돌려준다. 기록은 마지막 실패로부터 ttl 동안 유지된다. */
    int recordFailure(String key, Duration ttl);

    /** 현재 실패 횟수 (기록이 없거나 만료되면 0) */
    int getFailureCount(String key);

    void reset(String key);
}
