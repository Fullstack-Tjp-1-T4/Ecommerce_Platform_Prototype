package com.shop.global.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** JWT 키 길이 검사: 32바이트 미만이면 서버 시작 단계에서 실패 */
class JwtProviderKeyTest {

    @Test
    @DisplayName("비어 있으면 실패, 메시지에 설정 방법 안내")
    void empty() {
        assertThatThrownBy(() -> provider(""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET이 비어 있습니다");
        assertThatThrownBy(() -> provider(null)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("31바이트면 실패, 메시지에 바이트 수는 있지만 키 값은 없다")
    void tooShort() {
        String secret = "a".repeat(31);
        assertThatThrownBy(() -> provider(secret))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("31바이트")
                .hasMessageContaining("최소 32바이트")
                .message().doesNotContain(secret);
    }

    @Test
    @DisplayName("32바이트면 통과 (한글은 한 글자 3바이트라 11자=33바이트도 통과)")
    void enough() {
        assertThat(provider("a".repeat(32))).isNotNull();
        assertThat(provider("가".repeat(11))).isNotNull();
    }

    private static JwtProvider provider(String secret) {
        return new JwtProvider(new JwtProperties(secret, Duration.ofMinutes(15), Duration.ofMinutes(30), Duration.ofDays(7)));
    }
}
