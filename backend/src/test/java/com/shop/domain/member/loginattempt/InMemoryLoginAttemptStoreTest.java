package com.shop.domain.member.loginattempt;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 메모리 로그인 실패 저장소: 횟수 누적, 만료, 초기화 (Clock으로 시간 이동) */
class InMemoryLoginAttemptStoreTest {

    private static final Duration TTL = Duration.ofMinutes(10);

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-07T00:00:00Z"));
    private final InMemoryLoginAttemptStore store = new InMemoryLoginAttemptStore(clock);

    @Test
    @DisplayName("실패할 때마다 1씩 늘고, 마지막 실패로부터 TTL이 지나면 0으로 돌아간다")
    void countAndExpire() {
        assertThat(store.getFailureCount("a@test.com")).isZero();
        assertThat(store.recordFailure("a@test.com", TTL)).isEqualTo(1);
        clock.advance(Duration.ofMinutes(9));
        assertThat(store.recordFailure("a@test.com", TTL)).isEqualTo(2); // TTL이 다시 10분으로

        clock.advance(Duration.ofMinutes(9)); // 첫 실패로부터 18분, 마지막 실패로부터 9분
        assertThat(store.getFailureCount("a@test.com")).isEqualTo(2);

        clock.advance(Duration.ofMinutes(1)); // 마지막 실패로부터 10분
        assertThat(store.getFailureCount("a@test.com")).isZero();
        assertThat(store.recordFailure("a@test.com", TTL)).isEqualTo(1); // 새로 센다
    }

    @Test
    @DisplayName("reset하면 0, 다른 이메일은 영향 없음")
    void resetAndIsolation() {
        store.recordFailure("a@test.com", TTL);
        store.recordFailure("b@test.com", TTL);

        store.reset("a@test.com");

        assertThat(store.getFailureCount("a@test.com")).isZero();
        assertThat(store.getFailureCount("b@test.com")).isEqualTo(1);
    }
}
