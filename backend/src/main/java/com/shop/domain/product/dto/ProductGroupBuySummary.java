package com.shop.domain.product.dto;

import com.shop.domain.groupbuy.dto.ShippingFeeTierResponse;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** 상품 목록 카드·상품 상세에 붙는 대표 공동구매(가장 최근 1건) 요약 */
public record ProductGroupBuySummary(
        Long groupBuyId,
        GroupBuyStatus status,
        String originCountry,
        int itemPrice,
        @Schema(description = "개별 구매 시 배송비", example = "38000")
        int soloShippingFee,
        @Schema(description = "1인당 배송비: 확정 배송비가 있으면 그 값, 아니면 지금 새로 참여하면 내는 구간 배송비 (참여 인원 + 1명 기준)", example = "9000")
        int perPersonShippingFee,
        @Schema(description = "배송비 절감액 = 개별 배송비 - 1인당 배송비 (0 미만이면 0)", example = "28500")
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
        int remainingQuantity,
        @Schema(description = "1인당 최대 구매 수량", example = "3")
        int maxPerMember,
        LocalDateTime endAt,
        long dDay,
        @Schema(description = "제주·도서산간 배송 가능 여부 (기본 true)", example = "true")
        boolean remoteAreaShippable
) {
    /** dDay = 오늘부터 마감일까지 남은 날 (0이면 오늘 마감, 지났으면 음수) */
    public static ProductGroupBuySummary of(GroupBuy groupBuy, LocalDate today) {
        return new ProductGroupBuySummary(
                groupBuy.getId(),
                groupBuy.getStatus(),
                groupBuy.getOriginCountry(),
                groupBuy.getItemPrice(),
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
                groupBuy.getRemainingQuantity(),
                groupBuy.getMaxPerMember(),
                groupBuy.getEndAt(),
                ChronoUnit.DAYS.between(today, groupBuy.getEndAt().toLocalDate()),
                groupBuy.isRemoteAreaShippable()
        );
    }
}
