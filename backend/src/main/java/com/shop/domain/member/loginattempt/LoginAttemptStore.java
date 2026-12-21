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

    /**
     * 고정 기간 요청 횟수: 1 늘린 뒤 현재 횟수를 돌려준다. 기간은 그 키의 <b>첫</b> 요청부터 window 동안이고,
     * 그 사이 요청이 더 와도 늘어나지 않는다 (recordFailure는 마지막 실패부터 다시 셈). 기간이 지나면 1부터 다시 센다.
     * 현재 횟수는 {@link #getFailureCount(String)}로 읽는다.
     */
    int incrementWithinWindow(String key, Duration window);
}
