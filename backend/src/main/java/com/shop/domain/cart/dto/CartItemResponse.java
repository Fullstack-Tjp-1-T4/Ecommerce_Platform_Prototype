package com.shop.domain.cart.dto;

import com.shop.domain.cart.entity.CartItem;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/**
 * 장바구니 한 줄. itemTotalPrice = 가격 × 수량, totalPrice = itemTotalPrice + 1인당 배송비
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
    public static CartItemResponse of(CartItem cartItem, LocalDateTime now) {
        GroupBuy groupBuy = cartItem.getGroupBuy();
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
                groupBuy.getPerPersonShippingFee(),
                itemTotal + groupBuy.getPerPersonShippingFee(),
                groupBuy.getRemainingQuantity(),
                groupBuy.getMaxPerMember(),
                groupBuy.getStatus(),
                groupBuy.getEndAt(),
                groupBuy.isPurchasable(now)
        );
    }
}
