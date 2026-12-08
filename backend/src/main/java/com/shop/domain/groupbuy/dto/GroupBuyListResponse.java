package com.shop.domain.groupbuy.dto;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import java.time.LocalDateTime;

/** 공동구매 목록의 한 줄 */
public record GroupBuyListResponse(
        Long groupBuyId,
        Long productId,
        String productName,
        String thumbnailUrl,
        String originCountry,
        int itemPrice,
        int perPersonShippingFee,
        int targetCount,
        int participantCount,
        int achievementRate,
        int remainingQuantity,
        LocalDateTime startAt,
        LocalDateTime endAt,
        GroupBuyStatus status
) {
    public static GroupBuyListResponse from(GroupBuy groupBuy) {
        return new GroupBuyListResponse(
                groupBuy.getId(),
                groupBuy.getProduct().getId(),
                groupBuy.getProduct().getName(),
                groupBuy.getProduct().getThumbnailUrl(),
                groupBuy.getOriginCountry(),
                groupBuy.getItemPrice(),
                groupBuy.getPerPersonShippingFee(),
                groupBuy.getTargetCount(),
                groupBuy.getParticipantCount(),
                groupBuy.getAchievementRate(),
                groupBuy.getRemainingQuantity(),
                groupBuy.getStartAt(),
                groupBuy.getEndAt(),
                groupBuy.getStatus()
        );
    }
}
