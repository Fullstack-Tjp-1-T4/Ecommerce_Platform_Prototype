package com.shop.domain.groupbuy.dto;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 공동구매 목록의 한 줄 */
public record GroupBuyListResponse(
        Long groupBuyId,
        Long productId,
        String productName,
        String thumbnailUrl,
        String originCountry,
        int itemPrice,
        @Schema(description = "개별 구매 시 배송비", example = "38000")
        int soloShippingFee,
        @Schema(description = "1인당 배송비 = 배송비 총액 / 목표 인원 (올림)", example = "9500")
        int perPersonShippingFee,
        @Schema(description = "배송비 절감액 = 개별 배송비 - 1인당 배송비 (0 미만이면 0)", example = "28500")
        int savedShippingFee,
        @Schema(description = "배송비 절감률(%) = 절감액 / 개별 배송비 x 100, 내림", example = "75")
        int savingRate,
        int targetCount,
        int participantCount,
        int achievementRate,
        int remainingQuantity,
        @Schema(description = "1인당 최대 구매 수량", example = "3")
        int maxPerMember,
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
                groupBuy.getSoloShippingFee(),
                groupBuy.getPerPersonShippingFee(),
                groupBuy.getSavedShippingFee(),
                groupBuy.getSavingRate(),
                groupBuy.getTargetCount(),
                groupBuy.getParticipantCount(),
                groupBuy.getAchievementRate(),
                groupBuy.getRemainingQuantity(),
                groupBuy.getMaxPerMember(),
                groupBuy.getStartAt(),
                groupBuy.getEndAt(),
                groupBuy.getStatus()
        );
    }
}
