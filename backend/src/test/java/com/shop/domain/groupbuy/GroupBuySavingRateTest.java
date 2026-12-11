package com.shop.domain.groupbuy;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 배송비 절감액·절감률 계산 (GroupBuy.getSavingRate) */
class GroupBuySavingRateTest {

    @Test
    @DisplayName("계획서 예시: 개별 38,000원 → 1인 9,500원이면 절감액 28,500원, 75%")
    void planExample() {
        GroupBuy groupBuy = groupBuy(190000, 38000, 20);
        assertThat(groupBuy.getPerPersonShippingFee()).isEqualTo(9500);
        assertThat(groupBuy.getSavedShippingFee()).isEqualTo(28500);
        assertThat(groupBuy.getSavingRate()).isEqualTo(75);
    }

    @Test
    @DisplayName("절감률은 내림: 30,000원 → 20,000원이면 33.3%가 아니라 33")
    void floor() {
        assertThat(groupBuy(200000, 30000, 10).getSavingRate()).isEqualTo(33);
        // 99.9%도 100이 아니라 99 (1인 배송비 1원)
        assertThat(groupBuy(10, 1000, 10).getSavingRate()).isEqualTo(99);
    }

    @Test
    @DisplayName("개별 배송비가 0이면 0, 1인 배송비가 더 비싸면 절감액·절감률 0")
    void noSaving() {
        assertThat(groupBuy(100000, 0, 10).getSavingRate()).isZero();
        GroupBuy expensive = groupBuy(100000, 5000, 10);
        assertThat(expensive.getSavedShippingFee()).isZero();
        assertThat(expensive.getSavingRate()).isZero();
    }

    private GroupBuy groupBuy(int totalShippingFee, int soloShippingFee, int targetCount) {
        LocalDateTime now = LocalDateTime.of(2026, 12, 9, 0, 0);
        return GroupBuy.create(null, "일본", 45000, totalShippingFee, soloShippingFee,
                ShippingFeeTiers.flat((totalShippingFee + targetCount - 1) / targetCount), targetCount,
                targetCount * 2, GroupBuy.maxAllowedPerMember(targetCount * 2, targetCount), now, now.plusDays(7));
    }
}
