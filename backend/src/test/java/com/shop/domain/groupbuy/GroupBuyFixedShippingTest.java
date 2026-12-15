package com.shop.domain.groupbuy;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderItem;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 열 때 고정한 1인 배송비 (세 구간이 같은 값: 자동 오픈·추천값) */
class GroupBuyFixedShippingTest {

    private static final int FEE = 12_000;

    @Test
    @DisplayName("고정 배송비면 인원과 상관없이 1인 배송비가 같고, 다음 구간 안내(nextTier)는 null")
    void flatHasNoNextTier() {
        for (int participants : new int[] {0, 5, 9, 10, 15, 25}) {
            GroupBuy groupBuy = groupBuy(ShippingFeeTiers.flat(FEE), participants);
            assertThat(groupBuy.getPerPersonShippingFee()).isEqualTo(FEE);
            assertThat(groupBuy.joinShippingFee(true)).isEqualTo(FEE);
            assertThat(groupBuy.getNextTierParticipantsNeeded()).as("%d명", participants).isNull();
            assertThat(groupBuy.getNextTierShippingFee()).isNull();
        }
        assertThat(ShippingFeeTiers.flat(FEE).isFlat()).isTrue();
        assertThat(new ShippingFeeTiers(12_000, 9_000, 6_000).isFlat()).isFalse();
        // #41 구간 입력(구간마다 다른 배송비)은 지금처럼 다음 구간을 안내한다
        assertThat(groupBuy(new ShippingFeeTiers(12_000, 9_000, 6_000), 5).getNextTierParticipantsNeeded())
                .isEqualTo(5);
    }

    @Test
    @DisplayName("고정 배송비로 목표 달성 마감하면 확정 배송비 = 낸 배송비라 차액 환불이 0원")
    void flatCloseHasNoShippingRefund() {
        GroupBuy groupBuy = groupBuy(ShippingFeeTiers.flat(FEE), 3);
        Order order = Order.create(null, "ORD-TEST", "홍길동", "010-1234-5678", "서울");
        order.addItem(groupBuy, 2, groupBuy.joinShippingFee(false));
        OrderItem item = order.getOrderItems().get(0);

        ReflectionTestUtils.setField(groupBuy, "participantCount", 27); // 30명 구간까지 모였어도
        groupBuy.close();

        assertThat(groupBuy.getStatus()).isEqualTo(GroupBuyStatus.SUCCESS);
        assertThat(groupBuy.getFinalShippingFee()).isEqualTo(FEE);
        assertThat(item.getShippingFee()).isEqualTo(FEE);
        assertThat(item.getShippingOverpaid()).isZero();
    }

    @Test
    @DisplayName("판매 중단: OPEN이면 FAILED(확정 배송비 없음)로 바꾸고 true, SUCCESS·FAILED는 그대로 false")
    void failForDiscontinued() {
        GroupBuy open = groupBuy(ShippingFeeTiers.flat(FEE), 12); // 목표 이상이어도 판매 중단이면 FAILED
        assertThat(open.failForDiscontinued()).isTrue();
        assertThat(open.getStatus()).isEqualTo(GroupBuyStatus.FAILED);
        assertThat(open.getFinalShippingFee()).isNull();
        assertThat(open.failForDiscontinued()).isFalse();

        GroupBuy success = groupBuy(ShippingFeeTiers.flat(FEE), 12);
        success.close();
        assertThat(success.failForDiscontinued()).isFalse();
        assertThat(success.getStatus()).isEqualTo(GroupBuyStatus.SUCCESS);
        assertThat(success.getFinalShippingFee()).isEqualTo(FEE);
    }

    static GroupBuy groupBuy(ShippingFeeTiers tiers, int participants) {
        LocalDateTime now = LocalDateTime.of(2026, 12, 15, 12, 0);
        GroupBuy groupBuy = GroupBuy.create(null, "일본", 42_400, 120_000, 25_000, tiers, 10, 30, 3,
                now.minusDays(1), now.plusDays(13));
        ReflectionTestUtils.setField(groupBuy, "participantCount", participants);
        return groupBuy;
    }
}
