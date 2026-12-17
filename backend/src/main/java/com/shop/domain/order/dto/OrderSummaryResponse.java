package com.shop.domain.order.dto;

import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderItem;
import com.shop.domain.order.entity.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

/** 내 주문 목록의 한 줄 */
public record OrderSummaryResponse(
        Long orderId,
        String orderNumber,
        @Schema(description = "주문 이름 (예: AirPods Max 외 1건)")
        String orderName,
        OrderStatus status,
        @Schema(description = "주문 총액 (원)")
        int totalPrice,
        @Schema(description = "주문 상품 줄 수")
        int itemCount,
        @Schema(description = "첫 상품 썸네일")
        String thumbnailUrl,
        @Schema(description = "주문 시각")
        LocalDateTime orderedAt,
        @Schema(description = "구매 확정 시각 (확정 전이면 null)")
        LocalDateTime confirmedAt,
        @Schema(description = "주문 상품 목록 (orderItemId 오름차순, 취소된 상품 포함). 마이페이지 참여 내역은 "
                + "주문마다 items를 펼쳐 한 줄 = 주문 상품 1개로 쓰면 된다")
        List<OrderItemResponse> items) {

    public static OrderSummaryResponse from(Order order) {
        List<OrderItem> items = order.getOrderItems();
        String thumbnailUrl = items.isEmpty() ? null : items.get(0).getGroupBuy().getProduct().getThumbnailUrl();
        return new OrderSummaryResponse(order.getId(), order.getOrderNumber(), order.getOrderName(), order.getStatus(),
                order.getTotalPrice(), items.size(), thumbnailUrl, order.getCreatedAt(), order.getConfirmedAt(),
                items.stream().sorted(Comparator.comparing(OrderItem::getId)).map(OrderItemResponse::from).toList());
    }
}
