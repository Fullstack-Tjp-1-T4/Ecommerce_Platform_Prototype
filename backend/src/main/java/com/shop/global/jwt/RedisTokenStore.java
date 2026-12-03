package com.shop.global.jwt;

import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Redis 토큰 저장소 (app.token-store=redis 일 때만 사용).
 * - RT:{memberId}    → Refresh Token
 * - BL:{accessToken} → 로그아웃된 Access Token
 * TTL은 토큰의 남은 만료 시간이다.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.token-store", havingValue = "redis")
public class RedisTokenStore implements TokenStore {

    private static final String REFRESH_PREFIX = "RT:";
    private static final String BLACKLIST_PREFIX = "BL:";

    private final StringRedisTemplate redisTemplate;

    @Override
    public void saveRefreshToken(Long memberId, String refreshToken, Duration ttl) {
        if (ttl.isZero() || ttl.isNegative()) {
            return;
        }
        redisTemplate.opsForValue().set(REFRESH_PREFIX + memberId, refreshToken, ttl);
    }

    @Override
    public Optional<String> findRefreshToken(Long memberId) {
        return Optional.ofNullable(redisTemplate.opsForValue().get(REFRESH_PREFIX + memberId));
    }

    @Override
    public void deleteRefreshToken(Long memberId) {
        redisTemplate.delete(REFRESH_PREFIX + memberId);
    }

    @Override
    public void addToBlacklist(String accessToken, Duration ttl) {
        if (ttl.isZero() || ttl.isNegative()) {
            return;
        }
        redisTemplate.opsForValue().set(BLACKLIST_PREFIX + accessToken, "logout", ttl);
    }

    @Override
    public boolean isBlacklisted(String accessToken) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(BLACKLIST_PREFIX + accessToken));
    }
}
