package com.shop.domain.order.dto;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingStatus;
import java.time.LocalDateTime;

/** 배송 단계 변경 결과 */
public record ShippingStatusResponse(
        Long groupBuyId,
        GroupBuyStatus status,
        ShippingStatus shippingStatus,
        LocalDateTime deliveredAt) {

    public static ShippingStatusResponse from(GroupBuy groupBuy) {
        return new ShippingStatusResponse(groupBuy.getId(), groupBuy.getStatus(), groupBuy.getShippingStatus(),
                groupBuy.getDeliveredAt());
    }
}
