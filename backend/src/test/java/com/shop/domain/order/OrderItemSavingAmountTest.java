package com.shop.domain.order;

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

/**
 * OrderItem.getSavingAmount(): 혼자 살 때 배송비 - 실제 부담 배송비 (확정 배송비 기준, 음수면 0, 실패·취소면 null).
 * 예시 값: 혼자 배송비 38,000 / 구간 배송비 12,000(10명 미만) · 12,000(10~19명) · 9,000(20명 이상).
 */
class OrderItemSavingAmountTest {

    private static final int SOLO = 38_000;
    private static final ShippingFeeTiers TIERS = new ShippingFeeTiers(12_000, 12_000, 9_000);

    @Test
    @DisplayName("모집 중(확정 배송비 없음)이면 낸 배송비 기준 예상값: 38,000 - 12,000 = 26,000")
    void openUsesPaidFee() {
        GroupBuy groupBuy = groupBuy(SOLO, 5);
        OrderItem item = paidItem(groupBuy, 12_000, 1);

        assertThat(groupBuy.getFinalShippingFee()).isNull();
        assertThat(item.getSavingAmount()).isEqualTo(26_000);
    }

    @Test
    @DisplayName("확정 배송비가 낸 배송비보다 낮으면 차액 환불 전에도 확정 기준: 38,000 - 9,000 = 29,000")
    void finalFeeBeforeRefund() {
        GroupBuy groupBuy = groupBuy(SOLO, 5);
        OrderItem item = paidItem(groupBuy, 12_000, 1);

        closeWith(groupBuy, 25); // 20명 이상 → 확정 9,000

        assertThat(groupBuy.getFinalShippingFee()).isEqualTo(9_000);
        assertThat(item.getShippingRefundAmount()).isZero();
        assertThat(item.getSavingAmount()).isEqualTo(29_000);
    }

    @Test
    @DisplayName("차액 환불 후에도 같은 값 29,000 (환불액 3,000 = 낸 12,000 - 확정 9,000)")
    void sameAfterRefund() {
        GroupBuy groupBuy = groupBuy(SOLO, 5);
        OrderItem item = paidItem(groupBuy, 12_000, 1);
        closeWith(groupBuy, 25);

        item.getOrder().refundItemShipping(item, item.getShippingOverpaid());

        assertThat(item.getShippingRefundAmount()).isEqualTo(3_000);
        assertThat(item.getSavingAmount()).isEqualTo(29_000);
    }

    @Test
    @DisplayName("확정 배송비가 낸 배송비와 같거나 높으면 낸 배송비 기준 (더 받지 않음): 38,000 - 9,000 = 29,000")
    void finalFeeNotLower() {
        GroupBuy same = groupBuy(SOLO, 5);
        OrderItem sameItem = paidItem(same, 12_000, 1);
        closeWith(same, 12); // 10~19명 → 확정 12,000 = 낸 배송비
        assertThat(sameItem.getSavingAmount()).isEqualTo(26_000);

        GroupBuy higher = groupBuy(SOLO, 25);
        OrderItem higherItem = paidItem(higher, 9_000, 1); // 20명 구간에서 9,000원 내고 참여
        closeWith(higher, 12); // (인원이 줄어) 확정 12,000 > 낸 9,000
        assertThat(higherItem.getSavingAmount()).isEqualTo(29_000);
    }

    @Test
    @DisplayName("수량이 3개여도 배송비는 1인 1회라 절감액은 같다")
    void quantityDoesNotMultiply() {
        GroupBuy groupBuy = groupBuy(SOLO, 5);

        assertThat(paidItem(groupBuy, 12_000, 3).getSavingAmount()).isEqualTo(26_000);
    }

    @Test
    @DisplayName("낸 배송비가 혼자 배송비보다 크면 음수 대신 0")
    void neverNegative() {
        GroupBuy groupBuy = groupBuy(10_000, 5);

        assertThat(paidItem(groupBuy, 12_000, 1).getSavingAmount()).isZero();
    }

    @Test
    @DisplayName("혼자 배송비와 낸 배송비가 같으면 0")
    void zeroWhenEqual() {
        GroupBuy groupBuy = groupBuy(12_000, 5);

        assertThat(paidItem(groupBuy, 12_000, 1).getSavingAmount()).isZero();
    }

    @Test
    @DisplayName("취소·환불된 주문 상품은 null")
    void canceledItemIsNull() {
        OrderItem item = paidItem(groupBuy(SOLO, 5), 12_000, 1);

        item.getOrder().cancelItem(item);

        assertThat(item.isActive()).isFalse();
        assertThat(item.getSavingAmount()).isNull();
    }

    @Test
    @DisplayName("주문 전체 취소(참여 취소)도 null")
    void canceledOrderIsNull() {
        OrderItem item = paidItem(groupBuy(SOLO, 5), 12_000, 1);

        item.getOrder().cancel();

        assertThat(item.getSavingAmount()).isNull();
    }

    @Test
    @DisplayName("결제 승인 실패(FAILED) 주문은 null, 결제 대기(PENDING)는 예상값")
    void failedOrderIsNull() {
        GroupBuy groupBuy = groupBuy(SOLO, 5);
        Order pending = Order.create(null, "ORD-PENDING", "홍길동", "010-1234-5678", "서울");
        pending.addItem(groupBuy, 1, 12_000);
        assertThat(pending.getOrderItems().get(0).getSavingAmount()).isEqualTo(26_000);

        Order failed = Order.create(null, "ORD-FAILED", "홍길동", "010-1234-5678", "서울");
        failed.addItem(groupBuy, 1, 12_000);
        failed.markFailed();
        assertThat(failed.getOrderItems().get(0).getSavingAmount()).isNull();
    }

    @Test
    @DisplayName("모집 실패(FAILED) 공동구매는 환불 전이어도 null")
    void failedGroupBuyIsNull() {
        GroupBuy groupBuy = groupBuy(SOLO, 5);
        OrderItem item = paidItem(groupBuy, 12_000, 1);

        closeWith(groupBuy, 3); // 목표 10명 미달 → FAILED

        assertThat(groupBuy.getStatus()).isEqualTo(GroupBuyStatus.FAILED);
        assertThat(item.isActive()).isTrue();
        assertThat(item.getSavingAmount()).isNull();
    }

    private static OrderItem paidItem(GroupBuy groupBuy, int shippingFee, int quantity) {
        Order order = Order.create(null, "ORD-TEST", "홍길동", "010-1234-5678", "서울");
        order.addItem(groupBuy, quantity, shippingFee);
        order.markPaid();
        return order.getOrderItems().get(0);
    }

    /** 혼자 배송비 solo, 목표 10명, 한정 90개, 지금 참여 participants명인 모집 중 공동구매 */
    private static GroupBuy groupBuy(int solo, int participants) {
        LocalDateTime now = LocalDateTime.of(2026, 12, 15, 12, 0);
        GroupBuy groupBuy = GroupBuy.create(null, "일본", 42_400, 180_000, solo, TIERS, 10, 90, 3,
                now.minusDays(1), now.plusDays(13));
        ReflectionTestUtils.setField(groupBuy, "participantCount", participants);
        return groupBuy;
    }

    /** 최종 인원 participants명으로 마감 (목표 이상이면 SUCCESS + 확정 배송비, 미달이면 FAILED) */
    private static void closeWith(GroupBuy groupBuy, int participants) {
        ReflectionTestUtils.setField(groupBuy, "participantCount", participants);
        groupBuy.close();
    }
}
