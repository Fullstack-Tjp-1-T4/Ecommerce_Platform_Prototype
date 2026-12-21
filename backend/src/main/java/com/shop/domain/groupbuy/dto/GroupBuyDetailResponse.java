package com.shop.domain.groupbuy.dto;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;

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
        @Schema(description = "1인당 배송비: 확정 배송비가 있으면 그 값, 아니면 지금 새로 참여하면 내는 구간 배송비 (참여 인원 + 1명 기준)", example = "9000")
        int perPersonShippingFee,
        int savedShippingFee,
        @Schema(description = "배송비 절감률(%) = 절감액 / 개별 배송비 x 100, 내림", example = "75")
        int savingRate,
        @Schema(description = "인원 구간별 1인 배송비 (10명 미만 / 10~19명 / 20명 이상)")
        List<ShippingFeeTierResponse> shippingFeeTiers,
        @Schema(description = "다음 구간까지 더 필요한 참여 인원 (마지막 구간이거나 모집 중이 아니면 null)", example = "3")
        Integer nextTierParticipantsNeeded,
        @Schema(description = "다음 구간의 1인 배송비 (없으면 null)", example = "9000")
        Integer nextTierShippingFee,
        @Schema(description = "확정 1인 배송비 (목표 달성 마감 때 최종 인원 구간으로 확정, 그 전·실패면 null)", example = "9000")
        Integer finalShippingFee,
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
        LocalDateTime createdAt,
        @Schema(description = "제주·도서산간 배송 가능 여부 (기본 true)", example = "true")
        boolean remoteAreaShippable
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
                ShippingFeeTierResponse.listOf(groupBuy.getShippingFeeTiers()),
                groupBuy.getNextTierParticipantsNeeded(),
                groupBuy.getNextTierShippingFee(),
                groupBuy.getFinalShippingFee(),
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
                groupBuy.getCreatedAt(),
                groupBuy.isRemoteAreaShippable()
        );
    }
}
