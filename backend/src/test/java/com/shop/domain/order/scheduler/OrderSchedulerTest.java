package com.shop.domain.order.scheduler;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.order.service.GroupBuyStatusService;
import com.shop.domain.order.service.OrderService;
import com.shop.domain.payment.exception.RefundFailedException;
import com.shop.domain.payment.service.PaymentCleanupService;
import com.shop.domain.payment.service.PaymentService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * OrderScheduler 반복 처리 확인: 한 건이 실패해도 다음 건을 계속 처리하는지 본다.
 * (스케줄러는 test 프로필에서 빈으로 뜨지 않아서, 서비스를 mock으로 넣고 직접 만든다.
 * 서비스 자체의 마감·환불·확정 동작은 OrderPaymentIntegrationTest에서 확인한다)
 */
@ExtendWith(MockitoExtension.class)
class OrderSchedulerTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 10, 3, 0);

    @Mock
    GroupBuyStatusService groupBuyStatusService;

    @Mock
    PaymentService paymentService;

    @Mock
    OrderService orderService;

    @Mock
    PaymentCleanupService paymentCleanupService;

    OrderScheduler scheduler;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.atZone(SEOUL).toInstant(), SEOUL);
        scheduler = new OrderScheduler(groupBuyStatusService, paymentService, orderService, paymentCleanupService, clock);
    }

    @Test
    @DisplayName("마감: 가운데 공동구매 마감이 실패해도 나머지를 마감하고, 이어서 자동 환불까지 진행한다")
    void closeContinuesAfterFailure() {
        given(groupBuyStatusService.findClosableOpenIds(NOW)).willReturn(List.of(1L, 2L, 3L));
        given(groupBuyStatusService.close(1L, NOW)).willReturn(Optional.of(GroupBuyStatus.SUCCESS));
        given(groupBuyStatusService.close(2L, NOW)).willThrow(new IllegalStateException("DB 잠금 대기 시간 초과"));
        given(groupBuyStatusService.close(3L, NOW)).willReturn(Optional.of(GroupBuyStatus.FAILED));
        given(paymentService.findRefundTargetIds()).willReturn(List.of(10L));

        assertThatCode(() -> scheduler.closeGroupBuysAndRefund()).doesNotThrowAnyException();

        InOrder order = inOrder(groupBuyStatusService, paymentService);
        order.verify(groupBuyStatusService).close(1L, NOW);
        order.verify(groupBuyStatusService).close(2L, NOW);
        order.verify(groupBuyStatusService).close(3L, NOW);
        order.verify(paymentService).findRefundTargetIds();
        order.verify(paymentService).refundFailedGroupBuyItem(10L, NOW);
    }

    @Test
    @DisplayName("마감: 모든 마감이 실패해도 자동 환불은 돈다")
    void refundRunsEvenIfEveryCloseFails() {
        given(groupBuyStatusService.findClosableOpenIds(NOW)).willReturn(List.of(1L, 2L));
        given(groupBuyStatusService.close(1L, NOW)).willThrow(new IllegalStateException("실패 1"));
        given(groupBuyStatusService.close(2L, NOW)).willThrow(new IllegalStateException("실패 2"));
        given(paymentService.findRefundTargetIds()).willReturn(List.of(10L));

        assertThatCode(() -> scheduler.closeGroupBuysAndRefund()).doesNotThrowAnyException();

        verify(paymentService).refundFailedGroupBuyItem(10L, NOW);
    }

    @Test
    @DisplayName("자동 환불: 토스 환불 실패(RefundFailedException)나 예상 못 한 오류가 나도 다음 주문 상품을 환불한다")
    void refundContinuesAfterFailure() {
        given(groupBuyStatusService.findClosableOpenIds(NOW)).willReturn(List.of());
        given(paymentService.findRefundTargetIds()).willReturn(List.of(10L, 11L, 12L, 13L));
        given(paymentService.refundFailedGroupBuyItem(10L, NOW))
                .willThrow(new RefundFailedException(100L, "PROVIDER_ERROR", "환불 실패 23000원", "토스 오류"));
        given(paymentService.refundFailedGroupBuyItem(11L, NOW)).willReturn(true);
        given(paymentService.refundFailedGroupBuyItem(12L, NOW))
                .willThrow(new IllegalStateException("결제 정보가 없는 주문입니다"));
        given(paymentService.refundFailedGroupBuyItem(13L, NOW)).willReturn(true);

        assertThatCode(() -> scheduler.closeGroupBuysAndRefund()).doesNotThrowAnyException();

        InOrder order = inOrder(paymentService);
        order.verify(paymentService).refundFailedGroupBuyItem(10L, NOW);
        order.verify(paymentService).refundFailedGroupBuyItem(11L, NOW);
        order.verify(paymentService).refundFailedGroupBuyItem(12L, NOW);
        order.verify(paymentService).refundFailedGroupBuyItem(13L, NOW);
        verify(groupBuyStatusService, never()).close(any(), any());
    }

    @Test
    @DisplayName("자동 구매 확정: 한 주문 확정이 실패해도 다음 주문을 확정한다")
    void autoConfirmContinuesAfterFailure() {
        given(orderService.findAutoConfirmTargetIds(NOW)).willReturn(List.of(1L, 2L, 3L, 4L));
        given(orderService.autoConfirm(1L, NOW)).willReturn(true);
        willThrow(new IllegalStateException("DB 잠금 대기 시간 초과")).given(orderService).autoConfirm(2L, NOW);
        given(orderService.autoConfirm(3L, NOW)).willReturn(false); // 그사이 사용자가 직접 확정함
        given(orderService.autoConfirm(4L, NOW)).willReturn(true);

        assertThatCode(() -> scheduler.autoConfirmPurchases()).doesNotThrowAnyException();

        InOrder order = inOrder(orderService);
        order.verify(orderService).autoConfirm(1L, NOW);
        order.verify(orderService).autoConfirm(2L, NOW);
        order.verify(orderService).autoConfirm(3L, NOW);
        order.verify(orderService).autoConfirm(4L, NOW);
    }

    @Test
    @DisplayName("결제 정리: 한 주문 정리가 예외로 실패해도 다음 주문을 정리한다")
    void cleanupContinuesAfterFailure() {
        given(paymentCleanupService.findCleanupTargetIds(NOW)).willReturn(List.of(1L, 2L, 3L));
        given(paymentCleanupService.cleanUp(1L, NOW)).willReturn(true);
        willThrow(new IllegalStateException("DB 잠금 대기 시간 초과")).given(paymentCleanupService).cleanUp(2L, NOW);
        given(paymentCleanupService.cleanUp(3L, NOW)).willReturn(false);

        assertThatCode(() -> scheduler.cleanUpPayments()).doesNotThrowAnyException();

        InOrder order = inOrder(paymentCleanupService);
        order.verify(paymentCleanupService).cleanUp(1L, NOW);
        order.verify(paymentCleanupService).cleanUp(2L, NOW);
        order.verify(paymentCleanupService).cleanUp(3L, NOW);
    }

    @Test
    @DisplayName("대상이 없으면 처리 메서드를 부르지 않는다")
    void nothingToDo() {
        given(groupBuyStatusService.findClosableOpenIds(NOW)).willReturn(List.of());
        given(paymentService.findRefundTargetIds()).willReturn(List.of());
        given(orderService.findAutoConfirmTargetIds(NOW)).willReturn(List.of());
        given(paymentCleanupService.findCleanupTargetIds(NOW)).willReturn(List.of());

        scheduler.closeGroupBuysAndRefund();
        scheduler.autoConfirmPurchases();
        scheduler.cleanUpPayments();

        verify(paymentService, never()).refundFailedGroupBuyItem(any(), any());
        verify(orderService, never()).autoConfirm(any(), any());
        verify(paymentCleanupService, never()).cleanUp(any(), any());
    }
}
