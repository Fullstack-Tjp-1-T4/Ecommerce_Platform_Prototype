package com.shop.global.jwt;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class InMemoryTokenStoreTest {

    private final InMemoryTokenStore store = new InMemoryTokenStore();

    @Test
    @DisplayName("Refresh Token 저장·조회·삭제")
    void refreshToken() {
        store.saveRefreshToken(1L, "rt", Duration.ofMinutes(1));
        assertThat(store.findRefreshToken(1L)).contains("rt");

        store.deleteRefreshToken(1L);
        assertThat(store.findRefreshToken(1L)).isEmpty();
    }

    @Test
    @DisplayName("만료 시간이 지나면 조회되지 않는다")
    void expired() throws InterruptedException {
        store.addToBlacklist("at", Duration.ofMillis(20));
        assertThat(store.isBlacklisted("at")).isTrue();

        Thread.sleep(50);
        assertThat(store.isBlacklisted("at")).isFalse();
    }
}
