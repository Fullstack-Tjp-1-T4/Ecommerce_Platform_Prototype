package com.shop.global.log;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 로그에서 개인통관고유부호(P + 숫자 12자리)를 키 이름과 상관없이 가린다 */
class LogMaskingCustomsCodeTest {

    @Test
    void masksCustomsCodeAnywhere() {
        assertThat(LogMasking.mask("customsCode=P123456789012")).isEqualTo("customsCode=P****");
        assertThat(LogMasking.mask("{\"customsCode\":\"p123456789012\"}")).isEqualTo("{\"customsCode\":\"P****\"}");
        assertThat(LogMasking.mask("통관부호 P123456789012 확인")).isEqualTo("통관부호 P**** 확인");
        assertThat(LogMasking.mask("code: P010123456789")).isEqualTo("code: P****");
    }

    @Test
    void leavesOtherValuesAlone() {
        // 앞에 영문·숫자가 붙거나 숫자가 13자리 이상이면 다른 값
        assertThat(LogMasking.mask("orderNumber=AP123456789012")).isEqualTo("orderNumber=AP123456789012");
        assertThat(LogMasking.mask("id=P1234567890123")).isEqualTo("id=P1234567890123");
        assertThat(LogMasking.mask("id=P12345678901")).isEqualTo("id=P12345678901");
    }
}
