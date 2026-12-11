package com.shop.domain.product.dto;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/** 상품 목록 카드·상품 상세에 붙는 대표 공동구매(가장 최근 1건) 요약 */
public record ProductGroupBuySummary(
        Long groupBuyId,
        GroupBuyStatus status,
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
        LocalDateTime endAt,
        long dDay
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
                groupBuy.getTargetCount(),
                groupBuy.getParticipantCount(),
                groupBuy.getAchievementRate(),
                groupBuy.getRemainingQuantity(),
                groupBuy.getMaxPerMember(),
                groupBuy.getEndAt(),
                ChronoUnit.DAYS.between(today, groupBuy.getEndAt().toLocalDate())
        );
    }
}
