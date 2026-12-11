package com.shop.domain.groupbuy;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 인원 구간별 배송비: 구간 경계(10명·20명)와 다음 구간 안내 */
class ShippingFeeTiersTest {

    private final ShippingFeeTiers tiers = new ShippingFeeTiers(12_000, 9_000, 6_000);

    @Test
    @DisplayName("구간 경계: 9명까지 구간1, 10~19명 구간2, 20명부터 구간3")
    void feeFor() {
        assertThat(tiers.feeFor(0)).isEqualTo(12_000);
        assertThat(tiers.feeFor(9)).isEqualTo(12_000);
        assertThat(tiers.feeFor(10)).isEqualTo(9_000);
        assertThat(tiers.feeFor(19)).isEqualTo(9_000);
        assertThat(tiers.feeFor(20)).isEqualTo(6_000);
        assertThat(tiers.feeFor(250)).isEqualTo(6_000);
    }

    @Test
    @DisplayName("순서 검증: 인원이 많은 구간일수록 같거나 낮아야 하고, 0원은 허용, 음수는 불가")
    void isValid() {
        assertThat(tiers.isValid()).isTrue();
        assertThat(ShippingFeeTiers.flat(5_000).isValid()).isTrue();
        assertThat(ShippingFeeTiers.flat(0).isValid()).isTrue();
        assertThat(new ShippingFeeTiers(9_000, 10_000, 6_000).isValid()).isFalse();
        assertThat(new ShippingFeeTiers(12_000, 9_000, 9_500).isValid()).isFalse();
        assertThat(new ShippingFeeTiers(0, 0, -1).isValid()).isFalse();
    }

    @Test
    @DisplayName("참여할 때 배송비는 본인 포함 인원 기준(이미 참여 중이면 지금 인원), 다음 구간까지 필요한 인원·배송비")
    void joinAndNextTier() {
        GroupBuy groupBuy = groupBuyWithParticipants(9);
        assertThat(groupBuy.joinShippingFee(false)).isEqualTo(9_000);
        assertThat(groupBuy.joinShippingFee(true)).isEqualTo(12_000);
        assertThat(groupBuy.getPerPersonShippingFee()).isEqualTo(9_000);
        assertThat(groupBuy.getNextTierParticipantsNeeded()).isEqualTo(1);
        assertThat(groupBuy.getNextTierShippingFee()).isEqualTo(9_000);

        GroupBuy fifteen = groupBuyWithParticipants(15);
        assertThat(fifteen.getNextTierParticipantsNeeded()).isEqualTo(5);
        assertThat(fifteen.getNextTierShippingFee()).isEqualTo(6_000);

        GroupBuy twenty = groupBuyWithParticipants(20);
        assertThat(twenty.getNextTierParticipantsNeeded()).isNull();
        assertThat(twenty.getNextTierShippingFee()).isNull();
    }

    @Test
    @DisplayName("마감: SUCCESS면 최종 인원 구간으로 확정 배송비, FAILED면 없음. 확정 뒤 1인 배송비는 확정 값")
    void closeFixesFinalFee() {
        GroupBuy success = groupBuyWithParticipants(12);
        success.close();
        assertThat(success.getFinalShippingFee()).isEqualTo(9_000);
        assertThat(success.getPerPersonShippingFee()).isEqualTo(9_000);
        assertThat(success.getNextTierParticipantsNeeded()).isNull();

        GroupBuy failed = groupBuyWithParticipants(1);
        failed.close();
        assertThat(failed.getFinalShippingFee()).isNull();
    }

    private GroupBuy groupBuyWithParticipants(int participants) {
        LocalDateTime now = LocalDateTime.of(2026, 12, 11, 12, 0);
        GroupBuy groupBuy = GroupBuy.create(null, "미국", 10_000, 90_000, 12_000, tiers, 2, 100, 50,
                now.minusDays(1), now.plusDays(1));
        ReflectionTestUtils.setField(groupBuy, "participantCount", participants);
        return groupBuy;
    }
}
