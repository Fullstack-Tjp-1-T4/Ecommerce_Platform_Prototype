package com.shop.global.log;

import ch.qos.logback.classic.pattern.ThrowableProxyConverter;
import ch.qos.logback.classic.spi.IThrowableProxy;

/**
 * 스택 트레이스(예외 메시지·원인 예외 메시지 포함)에도 LogMasking을 적용한다. (logback-spring.xml의 %maskedEx)
 * logback이 패턴에 예외 출력이 없을 때 기본으로 붙이는 ThrowableProxyConverter를 그대로 이어받아 출력 형식은 같다.
 * 처리 안 된 예외(GlobalExceptionHandler)나 Hibernate SQL 오류 로그의 스택 트레이스에 입력값이 섞여도 가려진다.
 */
public class MaskingThrowableConverter extends ThrowableProxyConverter {

    @Override
    protected String throwableProxyToString(IThrowableProxy throwableProxy) {
        return LogMasking.mask(super.throwableProxyToString(throwableProxy));
    }
}
