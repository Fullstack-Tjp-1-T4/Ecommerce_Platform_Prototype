package com.shop.global.log;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class LogMaskingSecretTest {

    @Test
    @DisplayName("secret으로 끝나는 키(client_secret 등)도 가린다")
    void maskSecretKeys() {
        assertThat(LogMasking.mask("client_secret=abc123&code=xyz")).isEqualTo("client_secret=****&code=xyz");
        assertThat(LogMasking.mask("{\"client_secret\":\"abc123\"}")).isEqualTo("{\"client_secret\":\"****\"}");
        assertThat(LogMasking.mask("clientSecret: abc123")).isEqualTo("clientSecret: ****");
        assertThat(LogMasking.mask("secret=abc")).isEqualTo("secret=****");
    }
}
