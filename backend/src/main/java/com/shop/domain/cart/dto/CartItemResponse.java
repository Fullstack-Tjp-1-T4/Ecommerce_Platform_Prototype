package com.shop.domain.cart.dto;

import com.shop.domain.cart.entity.CartItem;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/**
 * 장바구니 한 줄. itemTotalPrice = 가격 × 수량, totalPrice = itemTotalPrice + 1인당 배송비
 * 1인당 배송비는 지금 주문하면 내는 인원 구간 배송비(예상값)다. 실제 금액은 주문 생성 응답의 totalPrice가 기준이다.
 * TODO: 수량이 여러 개일 때 1인당 배송비를 한 번만 낼지는 주문(백엔드C)과 맞춰 확정할 것. 지금은 한 번만 더한다.
 */
public record CartItemResponse(
        Long cartItemId,
        Long groupBuyId,
        Long productId,
        String productName,
        String thumbnailUrl,
        int itemPrice,
        int quantity,
        int itemTotalPrice,
        int perPersonShippingFee,
        int totalPrice,
        int remainingQuantity,
        @Schema(description = "1인당 최대 구매 수량 (수량 선택 상한으로 사용)", example = "3")
        int maxPerMember,
        GroupBuyStatus status,
        LocalDateTime endAt,
        boolean purchasable
) {
    /**
     * @param alreadyParticipating 이 회원이 이 공동구매에 이미 결제한 주문이 있는지 (있으면 인원이 늘지 않아 지금 구간 배송비)
     */
    public static CartItemResponse of(CartItem cartItem, LocalDateTime now, boolean alreadyParticipating) {
        GroupBuy groupBuy = cartItem.getGroupBuy();
        int shippingFee = groupBuy.joinShippingFee(alreadyParticipating);
        int itemTotal = groupBuy.getItemPrice() * cartItem.getQuantity();
        return new CartItemResponse(
                cartItem.getId(),
                groupBuy.getId(),
                groupBuy.getProduct().getId(),
                groupBuy.getProduct().getName(),
                groupBuy.getProduct().getThumbnailUrl(),
                groupBuy.getItemPrice(),
                cartItem.getQuantity(),
                itemTotal,
                shippingFee,
                itemTotal + shippingFee,
                groupBuy.getRemainingQuantity(),
                groupBuy.getMaxPerMember(),
                groupBuy.getStatus(),
                groupBuy.getEndAt(),
                groupBuy.isPurchasable(now)
        );
    }
}
