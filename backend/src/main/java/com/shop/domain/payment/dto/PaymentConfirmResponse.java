package com.shop.domain.payment.dto;

import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderStatus;
import com.shop.domain.payment.entity.Payment;
import com.shop.domain.payment.entity.PaymentStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 결제 승인 결과 */
public record PaymentConfirmResponse(
        @Schema(description = "주문 ID (주문 상세 API에 쓰는 번호)")
        Long orderId,
        @Schema(description = "주문 번호 (토스 orderId)")
        String orderNumber,
        @Schema(description = "주문 상태 (승인 성공이면 PAID)")
        OrderStatus orderStatus,
        @Schema(description = "결제 금액 (원)")
        int amount,
        @Schema(description = "결제수단 (예: 카드, 간편결제)")
        String method,
        PaymentStatus paymentStatus,
        LocalDateTime approvedAt) {

    public static PaymentConfirmResponse of(Order order, Payment payment) {
        return new PaymentConfirmResponse(order.getId(), order.getOrderNumber(), order.getStatus(), payment.getAmount(),
                payment.getMethod(), payment.getStatus(), payment.getApprovedAt());
    }
}
