package com.shop.domain.order.dto;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingStatus;
import com.shop.domain.order.entity.Carrier;
import com.shop.domain.order.entity.OrderItem;
import com.shop.domain.order.entity.OrderItemStatus;
import com.shop.domain.product.entity.Product;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 주문 상품 한 줄 (주문 상세, 내 주문 목록의 items) */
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
        LocalDateTime deliveredAt,
        @Schema(description = "공동구매 지금 참여 인원 (모집 현황 표시용)")
        int participantCount,
        @Schema(description = "공동구매 목표 인원")
        int targetCount,
        @Schema(description = "공동구매 모집 마감 시각")
        LocalDateTime endAt,
        @Schema(description = "혼자 살 때 배송비 (원). 공동구매 등록 후 바뀌지 않는 값")
        int soloShippingFee,
        @Schema(description = "배송비 절감액 (원) = soloShippingFee - 실제 부담 배송비. "
                + "확정 배송비 기준이라 차액 환불 전후 같은 값이고, 수량과 상관없이 1인 1회 기준. 음수면 0. "
                + "모집 중(확정 전)일 때는 지금 낸 배송비 기준의 예상값이며, 마감 때 인원 구간이 내려가면 더 커질 수 있다. "
                + "취소·환불된 주문 상품, 승인 실패 주문, 모집 실패 공동구매면 null",
                nullable = true, example = "29000")
        Integer savingAmount,
        @Schema(description = "국내 배송 택배사 코드. 운송장 등록 전이거나 취소·환불된 주문 상품이면 null",
                nullable = true, example = "CJ_LOGISTICS")
        Carrier carrier,
        @Schema(description = "택배사 이름 (화면 표시용). carrier가 null이면 null", nullable = true, example = "CJ대한통운")
        String carrierName,
        @Schema(description = "운송장 번호 (숫자만). 등록 전이거나 취소·환불된 주문 상품이면 null",
                nullable = true, example = "601234567890")
        String trackingNumber,
        @Schema(description = "택배사 조회 페이지 주소 (새 창으로 열기). 운송장이 없거나 조회 주소를 모르는 택배사면 null",
                nullable = true, example = "https://trace.cjlogistics.com/next/tracking.html?wblNo=601234567890")
        String trackingUrl) {

    /** 운송장 정보는 본인 주문 응답(내 주문 목록·주문 상세)에만 쓰이고, 취소·환불된 주문 상품이면 숨긴다 */
    public static OrderItemResponse from(OrderItem item) {
        GroupBuy groupBuy = item.getGroupBuy();
        Product product = groupBuy.getProduct();
        boolean showTracking = item.isActive() && item.getCarrier() != null && item.getTrackingNumber() != null;
        Carrier carrier = showTracking ? item.getCarrier() : null;
        return new OrderItemResponse(item.getId(), groupBuy.getId(), product.getId(), product.getName(),
                product.getThumbnailUrl(), item.getQuantity(), item.getItemPrice(), item.getShippingFee(),
                item.getAmount(), item.getShippingRefundAmount(), item.getStatus(), groupBuy.getStatus(), groupBuy.getShippingStatus(),
                groupBuy.getDeliveredAt(), groupBuy.getParticipantCount(), groupBuy.getTargetCount(), groupBuy.getEndAt(),
                groupBuy.getSoloShippingFee(), item.getSavingAmount(),
                carrier, carrier == null ? null : carrier.getDisplayName(),
                showTracking ? item.getTrackingNumber() : null, showTracking ? item.getTrackingUrl() : null);
    }
}
