package com.shop.domain.payment.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.OffsetDateTime;

/**
 * 토스 Payment 객체 중 우리가 쓰는 필드만 받는다. (나머지 필드는 무시)
 * status 예: DONE(승인 완료), CANCELED(전액 취소), PARTIAL_CANCELED(부분 취소), WAITING_FOR_DEPOSIT(가상계좌 입금 대기)
 * method 예: 카드, 간편결제, 계좌이체, 가상계좌
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TossPaymentResponse(
        String paymentKey,
        String orderId,
        String orderName,
        String status,
        String method,
        Long totalAmount,
        Long balanceAmount,
        OffsetDateTime requestedAt,
        OffsetDateTime approvedAt) {

    public boolean isDone() {
        return "DONE".equals(status);
    }
}
