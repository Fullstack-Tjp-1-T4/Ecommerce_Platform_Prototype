package com.shop.domain.payment.client;

/** 토스 결제 승인 요청 본문 (POST /v1/payments/confirm) */
public record TossConfirmRequest(String paymentKey, String orderId, long amount) {
}
