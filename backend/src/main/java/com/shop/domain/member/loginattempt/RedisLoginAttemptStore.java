package com.shop.domain.member.loginattempt;

import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Redis 로그인 실패 저장소 (서버가 여러 대일 때). 키: LA:{email}, 값: 실패 횟수, TTL: 차단 시간 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.token-store", havingValue = "redis")
public class RedisLoginAttemptStore implements LoginAttemptStore {

    private static final String PREFIX = "LA:";

    private final StringRedisTemplate redisTemplate;

    @Override
    public int recordFailure(String key, Duration ttl) {
        Long count = redisTemplate.opsForValue().increment(PREFIX + key);
        redisTemplate.expire(PREFIX + key, ttl);
        return count == null ? 1 : count.intValue();
    }

    @Override
    public int getFailureCount(String key) {
        String value = redisTemplate.opsForValue().get(PREFIX + key);
        return value == null ? 0 : Integer.parseInt(value);
    }

    @Override
    public void reset(String key) {
        redisTemplate.delete(PREFIX + key);
    }
}
