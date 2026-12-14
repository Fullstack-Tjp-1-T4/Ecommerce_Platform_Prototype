package com.shop.domain.order.dto;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingStatus;
import com.shop.domain.order.entity.OrderItem;
import com.shop.domain.order.entity.OrderItemStatus;
import com.shop.domain.product.entity.Product;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 주문 상세의 주문 상품 한 줄 */
public record OrderItemResponse(
        @Schema(description = "주문 상품 ID (리뷰 작성 때 orderItemId로 보냄)")
        Long orderItemId,
        Long groupBuyId,
        Long productId,
        String productName,
        String thumbnailUrl,
        int quantity,
        @Schema(description = "주문 당시 상품 1개 가격 (원)")
        int itemPrice,
        @Schema(description = "주문 당시 1인당 배송비 (원, 그때 인원 구간의 배송비)")
        int shippingFee,
        @Schema(description = "이 줄 결제 금액 = itemPrice × quantity + shippingFee")
        int amount,
        @Schema(description = "환불한 배송비 차액 (원). 목표 달성 마감 때 확정 배송비보다 더 낸 만큼, 환불 전이면 0")
        int shippingRefundAmount,
        @Schema(description = "ORDERED(주문됨) / CANCELED(취소·환불됨)")
        OrderItemStatus status,
        @Schema(description = "공동구매 상태 OPEN / SUCCESS / FAILED")
        GroupBuyStatus groupBuyStatus,
        @Schema(description = "배송 단계 NONE / READY / SHIPPING / DELIVERED")
        ShippingStatus shippingStatus,
        @Schema(description = "배송 완료 시각 (배송 전이면 null)")
        LocalDateTime deliveredAt) {

    public static OrderItemResponse from(OrderItem item) {
        GroupBuy groupBuy = item.getGroupBuy();
        Product product = groupBuy.getProduct();
        return new OrderItemResponse(item.getId(), groupBuy.getId(), product.getId(), product.getName(),
                product.getThumbnailUrl(), item.getQuantity(), item.getItemPrice(), item.getShippingFee(),
                item.getAmount(), item.getShippingRefundAmount(), item.getStatus(), groupBuy.getStatus(), groupBuy.getShippingStatus(),
                groupBuy.getDeliveredAt());
    }
}
