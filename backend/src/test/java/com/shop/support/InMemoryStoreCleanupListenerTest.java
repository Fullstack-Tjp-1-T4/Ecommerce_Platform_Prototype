package com.shop.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.domain.member.loginattempt.InMemoryLoginAttemptStore;
import com.shop.global.jwt.InMemoryTokenStore;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** InMemoryStoreCleanupListener: 앞 테스트에서 저장한 기록이 다음 테스트에 남지 않는다 */
@SpringBootTest
@ActiveProfiles("test")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class InMemoryStoreCleanupListenerTest {

    @Autowired
    InMemoryTokenStore tokenStore;

    @Autowired
    InMemoryLoginAttemptStore loginAttemptStore;

    @Test
    @Order(1)
    @DisplayName("1. 토큰·블랙리스트·로그인 실패 기록을 남긴다")
    void write() {
        tokenStore.saveRefreshToken(1L, "refresh", Duration.ofMinutes(10));
        tokenStore.addToBlacklist("access", Duration.ofMinutes(10));
        loginAttemptStore.recordFailure("a@test.com|127.0.0.1", Duration.ofMinutes(10));

        assertThat(tokenStore.findRefreshToken(1L)).isPresent();
        assertThat(loginAttemptStore.getFailureCount("a@test.com|127.0.0.1")).isEqualTo(1);
    }

    @Test
    @Order(2)
    @DisplayName("2. 다음 테스트에서는 모두 비어 있다")
    void cleared() {
        assertThat(tokenStore.findRefreshToken(1L)).isEmpty();
        assertThat(tokenStore.isBlacklisted("access")).isFalse();
        assertThat(loginAttemptStore.getFailureCount("a@test.com|127.0.0.1")).isZero();
    }
}
