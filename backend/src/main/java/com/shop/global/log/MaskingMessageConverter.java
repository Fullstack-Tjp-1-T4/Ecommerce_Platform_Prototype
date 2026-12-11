package com.shop.global.log;

import ch.qos.logback.classic.pattern.MessageConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

/**
 * 로그 메시지에 비밀번호·토큰·이메일·휴대폰 번호가 섞여 들어가도 가린다. (logback-spring.xml의 %maskedMsg)
 * 가리는 형태는 LogMasking 참고. 스택 트레이스는 MaskingThrowableConverter(%maskedEx)가 가린다.
 * 실수로 요청 DTO나 헤더를 통째로 로그에 남기거나, 예외 메시지에 입력값이 들어가도 새지 않게 한 번 더 막는다.
 */
public class MaskingMessageConverter extends MessageConverter {

    static final String MASK = LogMasking.MASK;

    @Override
    public String convert(ILoggingEvent event) {
        return mask(super.convert(event));
    }

    static String mask(String message) {
        return LogMasking.mask(message);
    }
}
