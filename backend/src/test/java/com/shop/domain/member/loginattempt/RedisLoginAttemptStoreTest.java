package com.shop.domain.member.loginattempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/** Redis 저장소의 고정 기간 횟수 (Redis 없이 명령만 확인) */
class RedisLoginAttemptStoreTest {

    private static final Duration WINDOW = Duration.ofMinutes(10);
    private static final String KEY = "LA:FIND_ACCOUNT#1.1.1.1";

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> ops = mock(ValueOperations.class);
    private final RedisLoginAttemptStore store = new RedisLoginAttemptStore(redis);

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(ops);
    }

    @Test
    @DisplayName("첫 요청(INCR=1)에서만 만료를 건다")
    void firstRequestSetsExpire() {
        when(ops.increment(KEY)).thenReturn(1L);
        assertThat(store.incrementWithinWindow("FIND_ACCOUNT#1.1.1.1", WINDOW)).isEqualTo(1);
        verify(redis).expire(KEY, WINDOW);
    }

    @Test
    @DisplayName("다음 요청은 만료를 다시 걸지 않는다 (기간이 늘어나지 않음)")
    void laterRequestKeepsExpire() {
        when(ops.increment(KEY)).thenReturn(5L);
        when(redis.getExpire(KEY)).thenReturn(300L);
        assertThat(store.incrementWithinWindow("FIND_ACCOUNT#1.1.1.1", WINDOW)).isEqualTo(5);
        verify(redis, never()).expire(anyString(), org.mockito.ArgumentMatchers.any(Duration.class));
    }

    @Test
    @DisplayName("만료가 없는 키(-1)가 남아 있으면 다시 건다 (영원히 막히지 않게)")
    void missingExpireIsRepaired() {
        when(ops.increment(KEY)).thenReturn(3L);
        when(redis.getExpire(KEY)).thenReturn(-1L);
        store.incrementWithinWindow("FIND_ACCOUNT#1.1.1.1", WINDOW);
        verify(redis).expire(KEY, WINDOW);
    }
}
