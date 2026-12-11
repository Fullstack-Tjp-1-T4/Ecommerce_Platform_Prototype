package com.shop.domain.payment.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 공동구매 실패 자동 환불 재시도 설정 (app.order.refund). 값을 넣지 않으면 아래 기본값을 쓴다.
 *
 * @param maxAttempts   주문 상품 1줄당 자동 환불 최대 시도 횟수 (첫 시도 포함). 다 실패하면 ERROR 로그를 남기고 자동 환불 대상에서 뺀다
 * @param retryInterval 실패한 뒤 다시 시도하기까지 기다리는 시간
 */
@ConfigurationProperties(prefix = "app.order.refund")
public record RefundRetryProperties(
        @DefaultValue("5") int maxAttempts,
        @DefaultValue("10m") Duration retryInterval) {
}
