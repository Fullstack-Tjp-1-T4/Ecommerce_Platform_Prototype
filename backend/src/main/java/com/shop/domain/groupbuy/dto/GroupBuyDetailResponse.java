package com.shop.domain.groupbuy.dto;

import com.shop.domain.groupbuy.entity.GroupBuy;
import io.swagger.v3.oas.annotations.media.Schema;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingStatus;
import java.time.LocalDateTime;

/** 공동구매 상세 (계산값: 1인당 배송비, 절약 배송비, 남은 수량, 달성률) */
public record GroupBuyDetailResponse(
        Long groupBuyId,
        Long productId,
        String productName,
        String thumbnailUrl,
        String originCountry,
        int itemPrice,
        int totalShippingFee,
        int soloShippingFee,
        int perPersonShippingFee,
        int savedShippingFee,
        @Schema(description = "배송비 절감률(%) = 절감액 / 개별 배송비 x 100, 내림", example = "75")
        int savingRate,
        int targetCount,
        int participantCount,
        int achievementRate,
        int maxCount,
        int currentCount,
        int remainingQuantity,
        @Schema(description = "1인당 최대 구매 수량", example = "3")
        int maxPerMember,
        LocalDateTime startAt,
        LocalDateTime endAt,
        GroupBuyStatus status,
        ShippingStatus shippingStatus,
        LocalDateTime deliveredAt,
        LocalDateTime createdAt
) {
    public static GroupBuyDetailResponse from(GroupBuy groupBuy) {
        return new GroupBuyDetailResponse(
                groupBuy.getId(),
                groupBuy.getProduct().getId(),
                groupBuy.getProduct().getName(),
                groupBuy.getProduct().getThumbnailUrl(),
                groupBuy.getOriginCountry(),
                groupBuy.getItemPrice(),
                groupBuy.getTotalShippingFee(),
                groupBuy.getSoloShippingFee(),
                groupBuy.getPerPersonShippingFee(),
                groupBuy.getSavedShippingFee(),
                groupBuy.getSavingRate(),
                groupBuy.getTargetCount(),
                groupBuy.getParticipantCount(),
                groupBuy.getAchievementRate(),
                groupBuy.getMaxCount(),
                groupBuy.getCurrentCount(),
                groupBuy.getRemainingQuantity(),
                groupBuy.getMaxPerMember(),
                groupBuy.getStartAt(),
                groupBuy.getEndAt(),
                groupBuy.getStatus(),
                groupBuy.getShippingStatus(),
                groupBuy.getDeliveredAt(),
                groupBuy.getCreatedAt()
        );
    }
}
