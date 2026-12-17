package com.shop.domain.order.dto;

import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderStatus;
import com.shop.domain.payment.dto.PaymentSummaryResponse;
import com.shop.domain.payment.entity.Payment;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;

/** 주문 상세 */
public record OrderDetailResponse(
        Long orderId,
        @Schema(description = "주문 번호 (토스 결제창 orderId)")
        String orderNumber,
        String orderName,
        @Schema(description = "PENDING(결제 대기) / PAID(결제 완료) / CONFIRMED(구매 확정) / CANCELED(취소·환불) / FAILED(승인 실패)")
        OrderStatus status,
        @Schema(description = "주문 총액 (원)")
        int totalPrice,
        @Schema(description = "환불된 금액 합계 (원)")
        int refundedAmount,
        String receiverName,
        String receiverPhone,
        String address,
        @Schema(description = "개인통관고유부호 마스킹 값 (P + * 8개 + 뒤 4자리). 입력하지 않았거나 보관 기간이 지나 지웠으면 null",
                example = "P********9012", nullable = true)
        String maskedCustomsCode,
        LocalDateTime orderedAt,
        LocalDateTime confirmedAt,
        @Schema(description = "지금 [참여 취소] 버튼을 보여도 되는지")
        boolean cancelable,
        @Schema(description = "지금 [구매 확정] 버튼을 보여도 되는지")
        boolean confirmable,
        List<OrderItemResponse> items,
        @Schema(description = "결제 정보 (결제 전이면 null)")
        PaymentSummaryResponse payment) {

    public static OrderDetailResponse of(Order order, Payment payment, LocalDateTime now) {
        return new OrderDetailResponse(order.getId(), order.getOrderNumber(), order.getOrderName(), order.getStatus(),
                order.getTotalPrice(), order.getRefundedAmount(), order.getReceiverName(), order.getReceiverPhone(),
                order.getAddress(), order.getMaskedCustomsCode(), order.getCreatedAt(), order.getConfirmedAt(), order.isCancelable(now),
                order.isConfirmable(), order.getOrderItems().stream().map(OrderItemResponse::from).toList(),
                PaymentSummaryResponse.from(payment));
    }
}
