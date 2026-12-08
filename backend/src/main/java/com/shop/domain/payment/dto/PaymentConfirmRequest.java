package com.shop.domain.payment.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 결제 승인 요청. 토스 결제창이 successUrl 뒤에 붙여 주는 paymentKey·orderId·amount를 그대로 보낸다.
 * 서버는 amount를 믿지 않고 주문 금액과 비교한다. (다르면 PAYMENT_001)
 */
public record PaymentConfirmRequest(
        @Schema(description = "successUrl의 paymentKey")
        @NotBlank(message = "paymentKey를 입력해 주세요.")
        @Size(max = 200, message = "paymentKey가 너무 깁니다.")
        String paymentKey,

        @Schema(description = "successUrl의 orderId (= 주문 생성 응답의 orderNumber)", example = "ORD20261207153000-K7QX2M9A")
        @NotBlank(message = "orderId(주문 번호)를 입력해 주세요.")
        @Size(max = 64, message = "orderId(주문 번호)가 너무 깁니다.")
        String orderId,

        @Schema(description = "successUrl의 amount (원)", example = "650000")
        @NotNull(message = "amount를 입력해 주세요.")
        @Positive(message = "amount는 1 이상이어야 합니다.")
        Integer amount) {
}
