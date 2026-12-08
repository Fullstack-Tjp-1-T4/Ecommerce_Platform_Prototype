package com.shop.domain.payment.client;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 토스 결제 취소 요청 본문 (POST /v1/payments/{paymentKey}/cancel).
 * cancelAmount가 null이면 보내지 않는다 (= 남은 금액 전부 취소).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TossCancelRequest(String cancelReason, Long cancelAmount) {
}
