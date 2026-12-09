package com.shop.domain.cart.dto;

import java.util.List;

/** 내 장바구니 (항목 목록 + 합계) */
public record CartResponse(
        List<CartItemResponse> items,
        int totalItemPrice,
        int totalShippingFee,
        int totalPrice
) {
    public static CartResponse from(List<CartItemResponse> items) {
        int totalItemPrice = items.stream().mapToInt(CartItemResponse::itemTotalPrice).sum();
        int totalShippingFee = items.stream().mapToInt(CartItemResponse::perPersonShippingFee).sum();
        return new CartResponse(items, totalItemPrice, totalShippingFee, totalItemPrice + totalShippingFee);
    }
}
