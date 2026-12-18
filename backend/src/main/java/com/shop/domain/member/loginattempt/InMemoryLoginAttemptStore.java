package com.shop.domain.member.loginattempt;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 메모리 로그인 실패 저장소 (기본값). 서버를 재시작하면 기록이 사라진다. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.token-store", havingValue = "memory", matchIfMissing = true)
public class InMemoryLoginAttemptStore implements LoginAttemptStore {

    /** 이 개수를 넘으면 만료된 기록을 한 번 정리한다 (없는 이메일로 계속 시도해 메모리가 늘어나는 것 방지) */
    private static final int CLEANUP_THRESHOLD = 10_000;

    private record Entry(int count, Instant expiresAt) {
    }

    private final Clock clock;
    private final Map<String, Entry> store = new ConcurrentHashMap<>();

    @Override
    public int recordFailure(String key, Duration ttl) {
        Instant now = clock.instant();
        if (store.size() > CLEANUP_THRESHOLD) {
            store.values().removeIf(entry -> !now.isBefore(entry.expiresAt()));
        }
        Entry updated = store.compute(key, (k, old) -> {
            int count = (old == null || !now.isBefore(old.expiresAt())) ? 1 : old.count() + 1;
            return new Entry(count, now.plus(ttl));
        });
        return updated.count();
    }

    @Override
    public int incrementWithinWindow(String key, Duration window) {
        Instant now = clock.instant();
        if (store.size() > CLEANUP_THRESHOLD) {
            store.values().removeIf(entry -> !now.isBefore(entry.expiresAt()));
        }
        Entry updated = store.compute(key, (k, old) -> (old == null || !now.isBefore(old.expiresAt()))
                ? new Entry(1, now.plus(window))
                : new Entry(old.count() + 1, old.expiresAt())); // 만료 시각은 첫 요청 기준 그대로
        return updated.count();
    }

    @Override
    public int getFailureCount(String key) {
        Entry entry = store.get(key);
        if (entry == null) {
            return 0;
        }
        if (!clock.instant().isBefore(entry.expiresAt())) {
            store.remove(key, entry);
            return 0;
        }
        return entry.count();
    }

    @Override
    public void reset(String key) {
        store.remove(key);
    }

    /** 기록을 모두 지운다. 테스트끼리 실패 횟수가 섞이지 않게 테스트가 끝날 때마다 부른다. (InMemoryStoreCleanupListener) */
    public void clear() {
        store.clear();
    }
}
