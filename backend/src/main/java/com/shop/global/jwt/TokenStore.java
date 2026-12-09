package com.shop.global.jwt;

import java.time.Duration;
import java.util.Optional;

/**
 * Refresh Token과 로그아웃된 Access Token(블랙리스트) 저장소.
 * app.token-store=memory(기본) → InMemoryTokenStore, redis → RedisTokenStore
 */
public interface TokenStore {

    void saveRefreshToken(Long memberId, String refreshToken, Duration ttl);

    Optional<String> findRefreshToken(Long memberId);

    void deleteRefreshToken(Long memberId);

    void addToBlacklist(String accessToken, Duration ttl);

    boolean isBlacklisted(String accessToken);
}
