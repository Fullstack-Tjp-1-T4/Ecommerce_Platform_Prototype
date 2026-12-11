package com.shop.domain.payment.service;

import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderStatus;
import com.shop.domain.order.repository.OrderRepository;
import com.shop.domain.payment.client.TossPaymentResponse;
import com.shop.domain.payment.client.TossPaymentsClient;
import com.shop.domain.payment.client.TossPaymentsException;
import com.shop.domain.payment.entity.PaymentEvent;
import com.shop.domain.payment.repository.PaymentLogRepository;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 결제 대기·보상 미완료 주문 정리 (정리 스케줄러가 주문마다 따로 부른다).
 * <p>
 * 대상
 * <ul>
 *   <li>결제 대기(PENDING)로 app.order.cleanup.pending-expire-after(기본 30분)가 지난 주문</li>
 *   <li>승인 실패(FAILED) 주문 중 보상 취소를 끝내지 못한 주문
 *       (payment_log에 COMPENSATION_LOOKUP_FAILED·COMPENSATION_CANCEL_FAILED가 있고 CANCEL 기록이 없음)</li>
 * </ul>
 * 처리: 주문을 잠그고 상태를 다시 확인한 뒤 토스에 orderId(= 주문 번호)로 승인된 결제를 조회한다.
 * <ul>
 *   <li>결제 없음(404 NOT_FOUND_PAYMENT) → PENDING은 CANCELED, FAILED는 그대로 두고 정리 완료 기록</li>
 *   <li>DONE이고 그 결제의 orderId가 이 주문 번호 → 토스 전액 취소 후 PENDING은 FAILED (서버가 승인 직후 죽은 경우 등)</li>
 *   <li>이미 취소·실패·만료(CANCELED·ABORTED·EXPIRED) → 돈이 묶여 있지 않으므로 PENDING은 CANCELED, 정리 완료 기록</li>
 *   <li>그 밖의 상태, 조회·취소 실패 → 바꾸지 않고 FAIL(CLEANUP_FAILED) 기록. 다음 실행에서 다시 시도</li>
 * </ul>
 * CLEANUP_FAILED가 app.order.cleanup.max-attempts(기본 5번)만큼 쌓이면 ERROR 로그를 남기고 대상에서 뺀다.
 * <p>
 * 결제 승인도 같은 주문 행을 잠그므로, 승인 중인 주문은 승인이 끝난 뒤(PAID) 정리 대상에서 빠진다.
 * 정리가 먼저 끝나면 그 뒤의 승인 요청은 PAYMENT_002로 막히고 토스 승인 API를 부르지 않으므로 돈은 나가지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentCleanupService {

    /** 정리 실패 (payment_log 결과 코드). 이 기록 수로 최대 횟수를 센다 */
    public static final String CLEANUP_FAILED = "CLEANUP_FAILED";
    /** 결제 대기 시간 초과로 취소 (토스에 승인된 결제 없음) */
    static final String PENDING_EXPIRED = "PENDING_EXPIRED";
    /** 토스에 승인된 결제가 남아 있어 취소함 */
    static final String CLEANUP_CANCELED = "CLEANUP_CANCELED";
    /** 토스에 승인된 결제가 없거나 이미 취소·실패·만료라 취소할 것이 없음 */
    static final String NOTHING_TO_CANCEL = "NOTHING_TO_CANCEL";

    private static final List<String> UNRESOLVED_COMPENSATION_CODES = List.of(
            PaymentService.COMPENSATION_LOOKUP_FAILED, PaymentService.COMPENSATION_CANCEL_FAILED);
    private static final Set<String> NO_MONEY_HELD_STATUSES = Set.of("CANCELED", "ABORTED", "EXPIRED");

    private final OrderRepository orderRepository;
    private final PaymentLogRepository paymentLogRepository;
    private final PaymentLogService paymentLogService;
    private final TossPaymentsClient tossPaymentsClient;
    private final TransactionRunner transactionRunner;
    private final PaymentCleanupProperties properties;

    /** 정리 대상 주문 ID: 오래된 결제 대기 + 보상 미완료 승인 실패. 최대 횟수만큼 실패한 주문은 뺀다 */
    @Transactional(readOnly = true)
    public List<Long> findCleanupTargetIds(LocalDateTime now) {
        List<Long> targets = Stream.concat(
                        orderRepository.findPendingIdsCreatedBefore(now.minus(properties.pendingExpireAfter())).stream(),
                        paymentLogRepository.findFailedOrderIdsWithUnresolvedCompensation(UNRESOLVED_COMPENSATION_CODES)
                                .stream())
                .distinct()
                .sorted()
                .toList();
        if (targets.isEmpty()) {
            return targets;
        }
        Set<Long> givenUp = new HashSet<>(paymentLogRepository.findOrderIdsWithResultCodeCountAtLeast(
                CLEANUP_FAILED, properties.maxAttempts()));
        return targets.stream().filter(id -> !givenUp.contains(id)).toList();
    }

    /**
     * 주문 1건 정리 (새 트랜잭션, READ_COMMITTED). 토스 조회·취소 실패는 이 안에서 FAIL로 기록하고 커밋한다.
     *
     * @return 정리를 끝냈으면 true (대상이 아니게 됐거나 실패해 다음에 다시 시도하면 false)
     */
    public boolean cleanUp(Long orderId, LocalDateTime now) {
        return Boolean.TRUE.equals(transactionRunner.inTransaction(() -> cleanUpInTransaction(orderId, now)));
    }

    private boolean cleanUpInTransaction(Long orderId, LocalDateTime now) {
        Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null || !isStillTarget(order, now)) {
            return false;
        }
        if (paymentLogRepository.countByOrderIdAndResultCode(orderId, CLEANUP_FAILED) >= properties.maxAttempts()) {
            return false;
        }

        TossPaymentResponse found;
        try {
            found = tossPaymentsClient.getPaymentByOrderId(order.getOrderNumber());
        } catch (TossPaymentsException e) {
            if (TossPaymentsClient.NOT_FOUND_PAYMENT.equals(e.getCode())) {
                return resolveWithoutPayment(order, "토스에 승인된 결제 없음");
            }
            return fail(order, "토스 결제 조회 실패 (code=" + e.getCode() + ")");
        }
        if (found == null || !order.getOrderNumber().equals(found.orderId())) {
            return fail(order, "조회한 토스 결제의 주문 번호가 다름 (tossOrderId=" + (found == null ? null : found.orderId()) + ")");
        }
        if (NO_MONEY_HELD_STATUSES.contains(found.status())) {
            return resolveWithoutPayment(order, "토스 결제 상태 " + found.status() + ", 취소할 것 없음");
        }
        if (!found.isDone()) {
            return fail(order, "토스 결제 상태 " + found.status() + "라 자동으로 정리하지 않음");
        }

        // 토스에는 승인된 결제가 있는데 우리 주문은 결제 대기·승인 실패: 돈만 빠져나간 상태라 취소한다
        TossPaymentResponse canceled;
        try {
            canceled = tossPaymentsClient.cancel(found.paymentKey(), "주문 처리 실패로 자동 취소", null,
                    "compensate-" + order.getOrderNumber());
        } catch (TossPaymentsException e) {
            return fail(order, "토스 결제 취소 실패 (code=" + e.getCode() + "): " + e.getMessage());
        }
        boolean wasPending = order.getStatus() == OrderStatus.PENDING;
        if (wasPending) {
            order.markFailed();
        }
        paymentLogService.record(order, PaymentEvent.CANCEL, CLEANUP_CANCELED,
                "토스에 남은 승인 결제 자동 취소 (" + canceled.status() + ")");
        log.warn("[결제 정리] 토스에 승인된 결제가 남아 있어 취소했습니다. orderNumber={}, 주문 상태 {} → {}",
                order.getOrderNumber(), wasPending ? OrderStatus.PENDING : OrderStatus.FAILED, order.getStatus());
        return true;
    }

    /** 잠근 뒤 다시 확인: 아직 오래된 결제 대기이거나, 보상 미완료 승인 실패인지 */
    private boolean isStillTarget(Order order, LocalDateTime now) {
        if (order.getStatus() == OrderStatus.PENDING) {
            return order.getCreatedAt() != null
                    && !order.getCreatedAt().isAfter(now.minus(properties.pendingExpireAfter()));
        }
        return order.getStatus() == OrderStatus.FAILED;
    }

    /** 토스에 돈이 묶여 있지 않음: PENDING은 CANCELED로, FAILED는 그대로 두고 정리 완료(CANCEL) 기록 */
    private boolean resolveWithoutPayment(Order order, String reason) {
        if (order.getStatus() == OrderStatus.PENDING) {
            order.cancel();
            paymentLogService.record(order, PaymentEvent.CANCEL, PENDING_EXPIRED,
                    "결제 대기 " + properties.pendingExpireAfter().toMinutes() + "분 초과로 자동 취소 (" + reason + ")");
            log.info("[결제 정리] 결제 대기 주문 자동 취소: orderNumber={}", order.getOrderNumber());
        } else {
            paymentLogService.record(order, PaymentEvent.CANCEL, NOTHING_TO_CANCEL, "보상 확인 완료: " + reason);
            log.info("[결제 정리] 승인 실패 주문 확인 완료 ({}): orderNumber={}", reason, order.getOrderNumber());
        }
        return true;
    }

    /** 정리 실패 기록. 이번 실패로 최대 횟수에 이르면 ERROR 로그 (이후 대상에서 빠진다) */
    private boolean fail(Order order, String reason) {
        paymentLogService.record(order, PaymentEvent.FAIL, CLEANUP_FAILED, reason);
        long failures = paymentLogRepository.countByOrderIdAndResultCode(order.getId(), CLEANUP_FAILED);
        if (failures >= properties.maxAttempts()) {
            log.error("[결제 정리 중단] {}번 실패해 더는 자동으로 정리하지 않습니다. 토스에서 결제를 직접 확인해야 합니다. "
                    + "orderNumber={}, status={}, lastReason={}", failures, order.getOrderNumber(), order.getStatus(), reason);
        } else {
            log.warn("[결제 정리] 실패 (다음 실행에서 다시 시도): orderNumber={}, reason={}", order.getOrderNumber(), reason);
        }
        return false;
    }
}
