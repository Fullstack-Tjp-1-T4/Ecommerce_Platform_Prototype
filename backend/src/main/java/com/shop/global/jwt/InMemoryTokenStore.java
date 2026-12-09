package com.shop.global.jwt;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 메모리 토큰 저장소 (Redis 없이 개발할 때 사용, 기본값).
 * 서버를 재시작하면 저장된 토큰이 사라지므로 다시 로그인해야 한다.
 */
@Component
@ConditionalOnProperty(name = "app.token-store", havingValue = "memory", matchIfMissing = true)
public class InMemoryTokenStore implements TokenStore {

    private static final String REFRESH_PREFIX = "RT:";
    private static final String BLACKLIST_PREFIX = "BL:";

    /** 값과 만료 시각을 함께 저장 */
    private record Entry(String value, Instant expiresAt) {
        boolean isExpired() {
            return Instant.now().isAfter(expiresAt);
        }
    }

    private final Map<String, Entry> store = new ConcurrentHashMap<>();

    @Override
    public void saveRefreshToken(Long memberId, String refreshToken, Duration ttl) {
        put(REFRESH_PREFIX + memberId, refreshToken, ttl);
    }

    @Override
    public Optional<String> findRefreshToken(Long memberId) {
        return get(REFRESH_PREFIX + memberId);
    }

    @Override
    public void deleteRefreshToken(Long memberId) {
        store.remove(REFRESH_PREFIX + memberId);
    }

    @Override
    public void addToBlacklist(String accessToken, Duration ttl) {
        put(BLACKLIST_PREFIX + accessToken, "logout", ttl);
    }

    @Override
    public boolean isBlacklisted(String accessToken) {
        return get(BLACKLIST_PREFIX + accessToken).isPresent();
    }

    /** 저장된 토큰을 모두 지운다. 테스트끼리 기록이 섞이지 않게 테스트가 끝날 때마다 부른다. (InMemoryStoreCleanupListener) */
    public void clear() {
        store.clear();
    }

    private void put(String key, String value, Duration ttl) {
        if (ttl.isZero() || ttl.isNegative()) {
            return;
        }
        store.values().removeIf(Entry::isExpired); // 만료된 항목 정리 (메모리 누수 방지)
        store.put(key, new Entry(value, Instant.now().plus(ttl)));
    }

    private Optional<String> get(String key) {
        Entry entry = store.get(key);
        if (entry == null) {
            return Optional.empty();
        }
        if (entry.isExpired()) {
            store.remove(key);
            return Optional.empty();
        }
        return Optional.of(entry.value());
    }
}
