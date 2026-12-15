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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

/** 인원 구간 배송비: 관리자가 한 값으로 등록한 경우(고정)와 자동 오픈 #41 구간(마감 인원별 차액 환불) */
class GroupBuyTierShippingTest {

    private static final int FEE = 12_000;
    /** 자동 오픈 LP 배송비 (GroupBuyPricingPolicy: 120,000÷10 / 180,000÷20 / 210,000÷30) */
    private static final ShippingFeeTiers LP_TIERS = new ShippingFeeTiers(12_000, 9_000, 7_000);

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
    @DisplayName("관리자가 세 구간을 같은 값으로 등록한 경우: 마감하면 확정 배송비 = 낸 배송비라 차액 0원")
    void flatCloseHasNoShippingRefund() {
        GroupBuy groupBuy = groupBuy(ShippingFeeTiers.flat(FEE), 3);
        OrderItem item = orderItem(groupBuy, groupBuy.joinShippingFee(false));

        ReflectionTestUtils.setField(groupBuy, "participantCount", 27);
        groupBuy.close();

        assertThat(groupBuy.getFinalShippingFee()).isEqualTo(FEE);
        assertThat(item.getShippingOverpaid()).isZero();
    }

    @ParameterizedTest(name = "마감 인원 {0}명 → 확정 {1}원, 12,000원 낸 사람 차액 {2}원, 9,000원 낸 사람 {3}원, 7,000원 낸 사람 {4}원")
    @CsvSource({"10, 9000, 3000, 0, 0", "19, 9000, 3000, 0, 0", "20, 7000, 5000, 2000, 0", "30, 7000, 5000, 2000, 0"})
    @DisplayName("자동 오픈 LP(#41 구간 12,000 / 9,000 / 7,000): 마감 인원 구간으로 확정 배송비, 더 낸 만큼 차액 환불")
    void autoOpenTierRefund(int participants, int finalFee, int refundFor12k, int refundFor9k, int refundFor7k) {
        GroupBuy groupBuy = groupBuy(LP_TIERS, 0);
        OrderItem paid12k = orderItem(groupBuy, 12_000);
        OrderItem paid9k = orderItem(groupBuy, 9_000);
        OrderItem paid7k = orderItem(groupBuy, 7_000);

        ReflectionTestUtils.setField(groupBuy, "participantCount", participants);
        groupBuy.close();

        assertThat(groupBuy.getStatus()).isEqualTo(GroupBuyStatus.SUCCESS);
        assertThat(groupBuy.getFinalShippingFee()).isEqualTo(finalFee);
        assertThat(paid12k.getShippingOverpaid()).isEqualTo(refundFor12k);
        assertThat(paid9k.getShippingOverpaid()).isEqualTo(refundFor9k);
        assertThat(paid7k.getShippingOverpaid()).isEqualTo(refundFor7k);
    }

    @Test
    @DisplayName("자동 오픈 LP: 참여할 때 내는 배송비는 본인 포함 인원 구간 (1~9번째 12,000 / 10~19번째 9,000 / 20번째부터 7,000)")
    void autoOpenJoinFee() {
        assertThat(groupBuy(LP_TIERS, 0).joinShippingFee(false)).isEqualTo(12_000);
        assertThat(groupBuy(LP_TIERS, 8).joinShippingFee(false)).isEqualTo(12_000);
        assertThat(groupBuy(LP_TIERS, 9).joinShippingFee(false)).isEqualTo(9_000);
        assertThat(groupBuy(LP_TIERS, 18).joinShippingFee(false)).isEqualTo(9_000);
        assertThat(groupBuy(LP_TIERS, 19).joinShippingFee(false)).isEqualTo(7_000);
        // 이미 참여 중인 회원이 또 주문하면 인원이 늘지 않으므로 지금 인원 구간
        assertThat(groupBuy(LP_TIERS, 9).joinShippingFee(true)).isEqualTo(12_000);
    }

    @Test
    @DisplayName("1인 최대 3개로 10명이 3개씩 사서 매진: 참여 10명 → SUCCESS, 확정 9,000원(구간2). 앞 9명은 3,000원씩 차액")
    void soldOutWithTenMembers() {
        GroupBuy groupBuy = groupBuy(LP_TIERS, 0);
        java.util.List<OrderItem> items = new java.util.ArrayList<>();
        for (int member = 1; member <= 10; member++) {
            items.add(orderItem(groupBuy, groupBuy.joinShippingFee(false), 3));
            ReflectionTestUtils.setField(groupBuy, "participantCount", member);
            ReflectionTestUtils.setField(groupBuy, "currentCount", member * 3);
        }
        assertThat(groupBuy.isSoldOut()).isTrue();

        groupBuy.close();

        assertThat(groupBuy.getStatus()).isEqualTo(GroupBuyStatus.SUCCESS);
        assertThat(groupBuy.getFinalShippingFee()).isEqualTo(9_000);
        assertThat(items.subList(0, 9)).allSatisfy(i -> assertThat(i.getShippingOverpaid()).isEqualTo(3_000));
        assertThat(items.get(9).getShippingFee()).isEqualTo(9_000);
        assertThat(items.get(9).getShippingOverpaid()).isZero();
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

    private static OrderItem orderItem(GroupBuy groupBuy, int shippingFee) {
        return orderItem(groupBuy, shippingFee, 1);
    }

    private static OrderItem orderItem(GroupBuy groupBuy, int shippingFee, int quantity) {
        Order order = Order.create(null, "ORD-TEST", "홍길동", "010-1234-5678", "서울");
        order.addItem(groupBuy, quantity, shippingFee);
        return order.getOrderItems().get(0);
    }

    static GroupBuy groupBuy(ShippingFeeTiers tiers, int participants) {
        LocalDateTime now = LocalDateTime.of(2026, 12, 15, 12, 0);
        GroupBuy groupBuy = GroupBuy.create(null, "일본", 42_400, 120_000, 25_000, tiers, 10, 30, 3,
                now.minusDays(1), now.plusDays(13));
        ReflectionTestUtils.setField(groupBuy, "participantCount", participants);
        return groupBuy;
    }
}
