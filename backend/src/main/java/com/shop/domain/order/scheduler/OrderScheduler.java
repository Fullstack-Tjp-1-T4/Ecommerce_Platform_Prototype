package com.shop.domain.order.scheduler;

import com.shop.domain.order.service.GroupBuyStatusService;
import com.shop.domain.order.service.OrderService;
import com.shop.domain.payment.exception.RefundFailedException;
import com.shop.domain.payment.service.PaymentCleanupService;
import com.shop.domain.payment.service.PaymentService;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 공동구매 마감·자동 환불·자동 구매 확정·결제 정리 스케줄러 (설계서 9-3, 백엔드C).
 * 한 건씩 따로 트랜잭션으로 처리해서, 한 건이 실패해도 나머지는 계속 처리한다.
 * 실행 주기는 application.yml에 app.order.close-cron / app.order.auto-confirm-cron / app.order.cleanup-cron을 넣으면 바꿀 수 있다.
 */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
public class OrderScheduler {

    private final GroupBuyStatusService groupBuyStatusService;
    private final PaymentService paymentService;
    private final OrderService orderService;
    private final PaymentCleanupService paymentCleanupService;
    private final Clock clock;

    /**
     * 1분마다: 마감 시각이 지났거나 한정 수량이 다 팔린 공동구매를 마감(목표 인원 이상 SUCCESS, 미달 FAILED)하고,
     * (매진은 결제 승인 때 바로 마감되므로 여기서는 그 전에 다 팔린 데이터 등을 처리하는 보조 역할)
     * FAILED 공동구매의 결제 완료 주문을 자동 환불하고, SUCCESS 공동구매에서 확정 배송비보다 더 낸 참여자에게
     * 차액만 부분 환불한다. 환불이 실패한 상품은 재시도 간격(기본 10분)이 지난 뒤 다시 시도하고,
     * 최대 횟수(기본 5번)를 넘기면 대상에서 빠진다. (두 환불 모두 같은 규칙)
     */
    @Scheduled(cron = "${app.order.close-cron:0 * * * * *}")
    public void closeGroupBuysAndRefund() {
        LocalDateTime now = LocalDateTime.now(clock);
        for (Long groupBuyId : groupBuyStatusService.findClosableOpenIds(now)) {
            try {
                groupBuyStatusService.close(groupBuyId, now);
            } catch (RuntimeException e) {
                log.error("공동구매 마감 실패 (다음 실행에서 다시 시도): groupBuyId={}", groupBuyId, e);
            }
        }
        for (Long orderItemId : paymentService.findRefundTargetIds()) {
            try {
                paymentService.refundFailedGroupBuyItem(orderItemId, LocalDateTime.now(clock));
            } catch (RuntimeException e) {
                String code = e instanceof RefundFailedException refundFailed
                        ? refundFailed.getTossCode() : e.getClass().getSimpleName();
                log.warn("자동 환불 실패 (재시도 간격이 지난 뒤 다시 시도): orderItemId={}, code={}", orderItemId, code);
            }
        }
        for (Long orderItemId : paymentService.findShippingRefundTargetIds()) {
            try {
                paymentService.refundShippingDifference(orderItemId, LocalDateTime.now(clock));
            } catch (RuntimeException e) {
                String code = e instanceof RefundFailedException refundFailed
                        ? refundFailed.getTossCode() : e.getClass().getSimpleName();
                log.warn("배송비 차액 환불 실패 (재시도 간격이 지난 뒤 다시 시도): orderItemId={}, code={}", orderItemId, code);
            }
        }
    }

    /** 매일 03:00: 배송 완료 후 7일이 지난 결제 완료 주문을 자동 구매 확정한다. */
    @Scheduled(cron = "${app.order.auto-confirm-cron:0 0 3 * * *}")
    public void autoConfirmPurchases() {
        LocalDateTime now = LocalDateTime.now(clock);
        int confirmed = 0;
        for (Long orderId : orderService.findAutoConfirmTargetIds(now)) {
            try {
                if (orderService.autoConfirm(orderId, now)) {
                    confirmed++;
                }
            } catch (RuntimeException e) {
                log.error("자동 구매 확정 실패: orderId={}", orderId, e);
            }
        }
        if (confirmed > 0) {
            log.info("자동 구매 확정 {}건", confirmed);
        }
    }

    /**
     * 10분마다: 오래된 결제 대기(PENDING) 주문과 보상 취소를 끝내지 못한 승인 실패 주문을 토스에 확인해 정리한다.
     * (PaymentCleanupService 참고)
     */
    @Scheduled(cron = "${app.order.cleanup-cron:0 */10 * * * *}")
    public void cleanUpPayments() {
        LocalDateTime now = LocalDateTime.now(clock);
        for (Long orderId : paymentCleanupService.findCleanupTargetIds(now)) {
            try {
                paymentCleanupService.cleanUp(orderId, now);
            } catch (RuntimeException e) {
                log.error("결제 정리 중 예상하지 못한 오류 (다음 실행에서 다시 시도): orderId={}", orderId, e);
            }
        }
    }
}
