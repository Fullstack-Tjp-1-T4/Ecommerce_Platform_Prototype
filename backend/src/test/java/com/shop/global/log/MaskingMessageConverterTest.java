package com.shop.global.log;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** 로그 마스킹: 비밀번호·토큰 값이 로그에 그대로 남지 않는다 */
@ExtendWith(OutputCaptureExtension.class)
class MaskingMessageConverterTest {

    @Test
    @DisplayName("key=value, JSON, Bearer, JWT 모양을 모두 **** 로 가린다")
    void mask() {
        assertThat(MaskingMessageConverter.mask("login password=Secret123 email=a@test.com"))
                .isEqualTo("login password=**** email=a@test.com");
        assertThat(MaskingMessageConverter.mask("{\"currentPassword\":\"old1234a\",\"newPassword\":\"new1234a\"}"))
                .isEqualTo("{\"currentPassword\":\"****\",\"newPassword\":\"****\"}");
        assertThat(MaskingMessageConverter.mask("{\"refreshToken\": \"abc.def.ghi\"}"))
                .isEqualTo("{\"refreshToken\": \"****\"}");
        assertThat(MaskingMessageConverter.mask("Authorization: Bearer eyJhbGciOi.eyJzdWIi.sig-1_2"))
                .isEqualTo("Authorization: ****");
        assertThat(MaskingMessageConverter.mask("header=Bearer abc.def"))
                .isEqualTo("header=Bearer ****");
        assertThat(MaskingMessageConverter.mask("token in text eyJhbGciOi.eyJzdWIi.c2ln end"))
                .isEqualTo("token in text **** end");
    }

    @Test
    @DisplayName("관계없는 메시지는 그대로 둔다")
    void keepNormalMessage() {
        String message = "[REQ] GET /api/members/me";
        assertThat(MaskingMessageConverter.mask(message)).isEqualTo(message);
        assertThat(MaskingMessageConverter.mask("[RES] POST /api/auth/login -> 401 (12ms)"))
                .isEqualTo("[RES] POST /api/auth/login -> 401 (12ms)");
        assertThat(MaskingMessageConverter.mask(null)).isNull();
    }

    @Test
    @DisplayName("실제 로그 출력(logback-spring.xml 패턴)에서도 가려진다")
    void maskedInRealLogOutput(CapturedOutput output) {
        Logger log = LoggerFactory.getLogger("com.shop.test");
        log.info("debug request password={} token={}", "Plain-Secret-1", "tok-value-xyz");

        assertThat(output.getOut()).contains("password=**** token=****")
                .doesNotContain("Plain-Secret-1").doesNotContain("tok-value-xyz");
    }
}
