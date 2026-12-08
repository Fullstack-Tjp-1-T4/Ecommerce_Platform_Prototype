package com.shop.domain.product.dto;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/** 상품 목록 카드에 붙는 대표 공동구매(가장 최근 1건) 요약 */
public record ProductGroupBuySummary(
        Long groupBuyId,
        GroupBuyStatus status,
        String originCountry,
        int itemPrice,
        int perPersonShippingFee,
        int targetCount,
        int participantCount,
        int achievementRate,
        int remainingQuantity,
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
                groupBuy.getPerPersonShippingFee(),
                groupBuy.getTargetCount(),
                groupBuy.getParticipantCount(),
                groupBuy.getAchievementRate(),
                groupBuy.getRemainingQuantity(),
                groupBuy.getEndAt(),
                ChronoUnit.DAYS.between(today, groupBuy.getEndAt().toLocalDate())
        );
    }
}
