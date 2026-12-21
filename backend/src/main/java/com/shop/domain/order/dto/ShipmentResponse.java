package com.shop.domain.order.dto;

import com.shop.domain.order.entity.Carrier;
import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderItem;
import com.shop.domain.order.entity.OrderItemStatus;
import com.shop.domain.order.entity.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 관리자 운송장 입력 화면의 한 줄 (배송 대상 주문 상품). 수령인 정보가 들어 있으므로 관리자 API에서만 쓴다 */
public record ShipmentResponse(
        Long orderItemId,
        Long orderId,
        String orderNumber,
        @Schema(description = "주문 상태 PAID / CONFIRMED")
        OrderStatus orderStatus,
        @Schema(description = "주문 상품 상태 (배송 대상은 ORDERED)")
        OrderItemStatus itemStatus,
        int quantity,
        String receiverName,
        String receiverPhone,
        String address,
        @Schema(nullable = true, example = "CJ_LOGISTICS")
        Carrier carrier,
        @Schema(nullable = true, example = "CJ대한통운")
        String carrierName,
        @Schema(description = "운송장 번호 (숫자만)", nullable = true, example = "601234567890")
        String trackingNumber,
        @Schema(description = "택배사 조회 페이지 주소 (입력한 번호 확인용)", nullable = true)
        String trackingUrl,
        @Schema(description = "운송장을 마지막으로 등록·수정·삭제한 시각", nullable = true)
        LocalDateTime trackingUpdatedAt) {

    public static ShipmentResponse from(OrderItem item) {
        Order order = item.getOrder();
        Carrier carrier = item.getCarrier();
        return new ShipmentResponse(item.getId(), order.getId(), order.getOrderNumber(), order.getStatus(),
                item.getStatus(), item.getQuantity(), order.getReceiverName(), order.getReceiverPhone(),
                order.getAddress(), carrier, carrier == null ? null : carrier.getDisplayName(),
                item.getTrackingNumber(), item.getTrackingUrl(), item.getTrackingUpdatedAt());
    }
}
