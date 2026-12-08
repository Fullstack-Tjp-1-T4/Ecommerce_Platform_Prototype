package com.shop.domain.order.dto;

import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;

/** 주문 생성 결과. 토스 결제창에는 orderId=orderNumber, orderName=orderName, amount=totalPrice로 넘긴다. */
public record OrderCreateResponse(
        @Schema(description = "주문 ID (주문 상세·취소·구매 확정 API에 쓰는 번호)", example = "1")
        Long orderId,
        @Schema(description = "주문 번호. 토스 결제창 orderId로 넘긴다.", example = "ORD20261207153000-K7QX2M9A")
        String orderNumber,
        @Schema(description = "토스 결제창 orderName", example = "AirPods Max 외 1건")
        String orderName,
        @Schema(description = "결제할 총액(원). 토스 결제창 amount로 넘긴다.", example = "650000")
        int totalPrice,
        @Schema(description = "주문 상태 (생성 직후 PENDING)", example = "PENDING")
        OrderStatus status) {

    public static OrderCreateResponse from(Order order) {
        return new OrderCreateResponse(order.getId(), order.getOrderNumber(), order.getOrderName(),
                order.getTotalPrice(), order.getStatus());
    }
}
