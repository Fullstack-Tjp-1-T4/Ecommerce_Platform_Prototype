package com.shop.domain.payment.dto;

import com.shop.domain.payment.entity.Payment;
import com.shop.domain.payment.entity.PaymentStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 주문 상세에 붙는 결제 정보 */
public record PaymentSummaryResponse(
        @Schema(description = "승인 금액 (원)")
        int amount,
        @Schema(description = "결제수단 (예: 카드, 간편결제)")
        String method,
        @Schema(description = "DONE(승인) / PARTIAL_CANCELED(일부 환불) / CANCELED(전액 환불)")
        PaymentStatus status,
        LocalDateTime approvedAt,
        LocalDateTime canceledAt) {

    /** 결제 전이면 null */
    public static PaymentSummaryResponse from(Payment payment) {
        if (payment == null) {
            return null;
        }
        return new PaymentSummaryResponse(payment.getAmount(), payment.getMethod(), payment.getStatus(),
                payment.getApprovedAt(), payment.getCanceledAt());
    }
}
