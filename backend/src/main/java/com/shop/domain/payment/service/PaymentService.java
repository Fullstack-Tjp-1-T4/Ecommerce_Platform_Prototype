package com.shop.domain.payment.service;

import com.shop.domain.cart.repository.CartItemRepository;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.order.entity.Order;
import com.shop.domain.order.entity.OrderItem;
import com.shop.domain.order.entity.OrderStatus;
import com.shop.domain.order.exception.OrderErrorCode;
import com.shop.domain.order.repository.OrderItemRepository;
import com.shop.domain.order.repository.OrderRepository;
import com.shop.domain.order.service.GroupBuyParticipationService;
import com.shop.domain.order.service.GroupBuyStatusService;
import com.shop.domain.payment.client.TossPaymentResponse;
import com.shop.domain.payment.client.TossPaymentsClient;
import com.shop.domain.payment.client.TossPaymentsException;
import com.shop.domain.payment.dto.PaymentConfirmRequest;
import com.shop.domain.payment.dto.PaymentConfirmResponse;
import com.shop.domain.payment.entity.Payment;
import com.shop.domain.payment.entity.PaymentEvent;
import com.shop.domain.payment.entity.PaymentLog;
import com.shop.domain.payment.exception.PaymentErrorCode;
import com.shop.domain.payment.exception.RefundFailedException;
import com.shop.domain.payment.repository.PaymentLogRepository;
import com.shop.domain.payment.repository.PaymentRepository;
import com.shop.global.exception.CustomException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 결제 승인·환불 (토스페이먼츠).
 *
 * 본 작업은 TransactionRunner.inTransaction(새 트랜잭션, READ_COMMITTED)으로 하고,
 * 실패하면 그 트랜잭션이 완전히 끝난 뒤(잠금 해제·DB 연결 반납 후) 실패 기록·주문 FAILED·토스 보상 취소를 한다.
 * (이유는 TransactionRunner 주석 참고)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    /** 자동 환불 중 토스가 아닌 오류로 실패 (payment_log 결과 코드) */
    static final String REFUND_UNEXPECTED_ERROR = "UNEXPECTED_ERROR";

    /** 보상 취소 전 토스 결제 조회가 실패해 취소하지 않음 (payment_log 결과 코드) */
    public static final String COMPENSATION_LOOKUP_FAILED = "COMPENSATION_LOOKUP_FAILED";

    /** 결제 키가 이 주문의 토스 결제가 아니라 취소하지 않음 (payment_log 결과 코드) */
    static final String COMPENSATION_SKIPPED = "COMPENSATION_SKIPPED";

    /** 보상 취소 요청이 실패함 (payment_log 결과 코드. 토스 에러 코드는 메시지에 남긴다) */
    public static final String COMPENSATION_CANCEL_FAILED = "COMPENSATION_CANCEL_FAILED";
    /** 배송비 차액 환불 성공 (payment_log 결과 코드, 주문 상품 ID와 함께 남는다) */
    public static final String SHIPPING_REFUND = "SHIPPING_REFUND";

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentLogRepository paymentLogRepository;
    private final CartItemRepository cartItemRepository;
    private final GroupBuyParticipationService participationService;
    private final GroupBuyStatusService groupBuyStatusService;
    private final TossPaymentsClient tossPaymentsClient;
    private final PaymentLogService paymentLogService;
    private final TransactionRunner transactionRunner;
    private final RefundRetryProperties refundRetryProperties;
    private final Clock clock;

    /**
     * 결제 승인 (POST /api/payments/confirm, 설계서 9-3 흐름 ④~⑤). 한 트랜잭션으로 처리한다.
     * 주문 잠금 → 금액 비교 → 판매 수량·참여 인원 증가 → 토스 승인 → 결제 저장·PAID → 장바구니 비움
     * → 다 팔린 공동구매 바로 마감(C29, 결과는 마감 시각 마감과 같은 규칙)
     * <ul>
     *   <li>금액이 다르면 토스를 부르지 않고 PAYMENT_001</li>
     *   <li>수량 부족·마감(매진 마감 포함)이면 토스를 부르지 않고 ORDER_002 / GROUP_BUY_004</li>
     *   <li>토스 승인이 거절되면 PAYMENT_003</li>
     *   <li>실패하면 전체 롤백 후 주문 FAILED + payment_log FAIL.
     *       토스에서 승인됐을 수 있으면(응답 없음·승인 후 오류) 토스 취소 API로 보상한다.</li>
     *   <li>이미 승인된 주문에 같은 paymentKey로 다시 요청하면(새로고침·중복 클릭) 저장된 결과를 그대로 돌려준다</li>
     * </ul>
     */
    public PaymentConfirmResponse confirm(Long memberId, PaymentConfirmRequest request) {
        ConfirmAttempt attempt = new ConfirmAttempt(request.paymentKey());
        try {
            return transactionRunner.inTransaction(() -> confirmInTransaction(memberId, request, attempt));
        } catch (RuntimeException e) {
            if (attempt.isStarted()) {
                handleConfirmFailure(attempt); // 승인 트랜잭션이 끝나 잠금·DB 연결이 풀린 뒤
            }
            throw e;
        }
    }

    private PaymentConfirmResponse confirmInTransaction(Long memberId, PaymentConfirmRequest request,
                                                        ConfirmAttempt attempt) {
        LocalDateTime now = LocalDateTime.now(clock);
        Order order = orderRepository.findByOrderNumberForUpdate(request.orderId())
                .orElseThrow(() -> new CustomException(OrderErrorCode.ORDER_NOT_FOUND));
        if (!order.isOwnedBy(memberId)) {
            throw new CustomException(OrderErrorCode.NOT_ORDER_OWNER);
        }
        if (order.getStatus() != OrderStatus.PENDING) {
            return alreadyProcessed(order, request.paymentKey());
        }

        // 여기부터 실패하면 트랜잭션이 끝난 뒤 handleConfirmFailure가 주문 FAILED·FAIL 로그(·토스 취소)를 처리한다
        attempt.start(order.getId(), order.getOrderNumber());

        // ① 금액 비교: 다르면 토스를 부르지 않는다
        if (request.amount() != order.getTotalPrice()) {
            attempt.fail(PaymentErrorCode.AMOUNT_MISMATCH.getCode(),
                    "요청 금액 " + request.amount() + "원, 주문 금액 " + order.getTotalPrice() + "원");
            throw new CustomException(PaymentErrorCode.AMOUNT_MISMATCH);
        }

        // ② 판매 수량·참여 인원 증가 (조건부 UPDATE). 수량 부족·마감이면 토스를 부르지 않는다
        try {
            participationService.join(order, now);
        } catch (CustomException e) {
            attempt.fail(e.getErrorCode().getCode(), e.getMessage());
            throw e;
        }

        // ③ 토스 승인 (같은 주문은 같은 멱등키 → 토스에서 두 번 승인되지 않는다)
        TossPaymentResponse toss;
        attempt.tossMayHaveApproved = true;
        try {
            toss = tossPaymentsClient.confirm(request.paymentKey(), order.getOrderNumber(), order.getTotalPrice(),
                    "confirm-" + order.getOrderNumber());
        } catch (TossPaymentsException e) {
            attempt.tossMayHaveApproved = e.isUnknownResult();
            attempt.fail(e.getCode(), e.getMessage());
            throw new CustomException(PaymentErrorCode.APPROVAL_FAILED, approvalFailedMessage(e.getMessage()));
        }
        if (!toss.isDone()) {
            attempt.fail("NOT_DONE", "토스 결제 상태가 " + toss.status() + "입니다. (가상계좌 등 입금 대기 결제는 지원하지 않음)");
            throw new CustomException(PaymentErrorCode.APPROVAL_FAILED,
                    approvalFailedMessage("바로 결제가 끝나지 않는 결제수단입니다. 카드·간편결제로 다시 결제해 주세요."));
        }
        // 토스 승인 뒤 아래(커밋 포함)에서 실패하면 롤백 후 토스 결제를 취소한다 (보상 처리)
        attempt.fail("DB_ERROR_AFTER_APPROVAL", "토스 승인 후 주문 처리 중 오류");

        // ④ 결제 저장 → PAID → 장바구니 비움 → 승인 로그
        Payment payment = paymentRepository.save(Payment.approve(order, request.paymentKey(), order.getTotalPrice(),
                toss.method(), toLocalDateTime(toss.approvedAt(), now)));
        order.markPaid();
        clearCart(memberId, order);
        groupBuyStatusService.closeSoldOut(order); // 이 결제로 한정 수량이 다 팔렸으면 바로 마감 (C29)
        paymentLogService.record(order, PaymentEvent.APPROVE, toss.status(),
                "결제 승인 " + order.getTotalPrice() + "원 (" + toss.method() + ")");
        log.info("결제 승인 완료: orderNumber={}, amount={}", order.getOrderNumber(), order.getTotalPrice());
        return PaymentConfirmResponse.of(order, payment);
    }

    /**
     * 토스 환불. 주문 트랜잭션 안에서 맨 마지막에 부른다.
     * 호출 전에 주문·주문 상품 상태를 먼저 바꿔 두고, 토스 취소가 실패하면 RefundFailedException(PAYMENT_004)으로
     * 그 변경까지 함께 롤백한다. 호출한 쪽은 트랜잭션이 끝난 뒤 recordRefundFailure로 실패를 기록한다.
     * 같은 환불은 같은 멱등키로 보내서, 다시 시도해도 토스에서 두 번 환불되지 않는다.
     *
     * @param cancelAmount 이번에 환불할 금액 (원)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void refund(Order order, int cancelAmount, String reason, String idempotencyKey, LocalDateTime now) {
        refund(order, null, cancelAmount, reason, idempotencyKey, now);
    }

    /** 토스 환불. orderItemId가 있으면 결과 로그(CANCEL)에 주문 상품 ID를 함께 남긴다 */
    private void refund(Order order, Long orderItemId, int cancelAmount, String reason, String idempotencyKey,
                        LocalDateTime now) {
        Payment payment = paymentRepository.findByOrderId(order.getId())
                .orElseThrow(() -> new IllegalStateException("결제 정보가 없는 주문입니다: orderId=" + order.getId()));
        payment.cancel(order.getActiveAmount(), now);
        try {
            tossPaymentsClient.cancel(payment.getPaymentKey(), reason, (long) cancelAmount, idempotencyKey);
        } catch (TossPaymentsException e) {
            throw new RefundFailedException(order.getId(), e.getCode(),
                    "환불 실패 " + cancelAmount + "원 (" + reason + "): " + e.getMessage(), e.getMessage());
        }
        String message = reason + " (" + cancelAmount + "원 환불)";
        if (orderItemId == null) {
            paymentLogService.record(order, PaymentEvent.CANCEL, payment.getStatus().name(), message);
        } else {
            paymentLogRepository.save(PaymentLog.ofItem(order, orderItemId, PaymentEvent.CANCEL, SHIPPING_REFUND, message));
        }
    }

    /** 환불 실패 기록. 환불하려던 트랜잭션이 롤백된 뒤에 부른다. */
    public void recordRefundFailure(RefundFailedException e) {
        paymentLogService.recordInNewTransaction(e.getOrderId(), PaymentEvent.FAIL, e.getTossCode(), e.getDetail());
    }

    /**
     * 자동 환불 대상 주문 상품 ID (실패한 공동구매에 들어 있는 결제 완료 주문 상품).
     * 자동 환불이 최대 횟수(app.order.refund.max-attempts)만큼 실패한 상품은 사람이 처리하도록 뺀다.
     */
    @Transactional(readOnly = true)
    public List<Long> findRefundTargetIds() {
        return withoutGivenUp(orderItemRepository.findRefundTargetIds());
    }

    /**
     * 배송비 차액 환불 대상 주문 상품 ID: 목표 달성(SUCCESS)한 공동구매의 결제 완료·구매 확정 주문 상품 중
     * 확정 배송비보다 더 냈고 아직 차액을 돌려받지 않은 것. 최대 횟수만큼 실패한 상품은 뺀다. (자동 환불과 같은 기준)
     */
    @Transactional(readOnly = true)
    public List<Long> findShippingRefundTargetIds() {
        return withoutGivenUp(orderItemRepository.findShippingRefundTargetIds());
    }

    /** 환불이 최대 횟수(app.order.refund.max-attempts)만큼 실패한 주문 상품을 뺀다 (사람이 처리) */
    private List<Long> withoutGivenUp(List<Long> targets) {
        if (targets.isEmpty()) {
            return targets;
        }
        Set<Long> givenUp = new HashSet<>(paymentLogRepository.findOrderItemIdsWithEventCountAtLeast(
                PaymentEvent.FAIL, refundRetryProperties.maxAttempts()));
        return targets.stream().filter(id -> !givenUp.contains(id)).toList();
    }

    /**
     * 실패(FAILED)한 공동구매의 주문 상품 1줄 자동 환불 (스케줄러가 상품마다 따로 부른다).
     * 장바구니 주문이면 그 줄만 부분 환불하고, 남은 상품이 없으면 주문은 CANCELED가 된다.
     * 판매 수량·참여 인원은 마감 당시 기록으로 남겨 두고 되돌리지 않는다.
     * <p>
     * 환불이 실패하면(토스 오류든 그 밖의 오류든) 그 주문 상품 ID로 FAIL 로그를 남기고 예외를 다시 던진다.
     * 다음 시도는 그 상품의 마지막 실패에서 app.order.refund.retry-interval(기본 10분)이 지난 뒤이고,
     * max-attempts(기본 5번)만큼 실패하면 ERROR 로그를 남기고 더는 시도하지 않는다. (같은 주문의 다른 상품은 따로 센다)
     *
     * @return 이번에 환불했으면 true (이미 처리됐거나 재시도 대기 중·횟수 초과면 false)
     */
    public boolean refundFailedGroupBuyItem(Long orderItemId, LocalDateTime now) {
        return runItemRefund(orderItemId, () -> refundFailedGroupBuyItemInTransaction(orderItemId, now));
    }

    /**
     * 목표 달성 공동구매의 배송비 차액 환불 1건 (스케줄러가 상품마다 따로 부른다).
     * 확정 배송비보다 더 낸 만큼만 토스 부분 취소로 돌려준다. 주문 상품은 취소하지 않고 주문은 PAID(·CONFIRMED) 그대로,
     * 결제는 PARTIAL_CANCELED가 된다. 멱등키는 "shipping-refund-item-{주문 상품 ID}"라 다시 시도해도 두 번 환불되지 않는다.
     * 실패 기록·재시도 간격·최대 횟수는 refundFailedGroupBuyItem(자동 환불)과 같다.
     *
     * @return 이번에 환불했으면 true (대상이 아니게 됐거나 재시도 대기 중·횟수 초과면 false)
     */
    public boolean refundShippingDifference(Long orderItemId, LocalDateTime now) {
        return runItemRefund(orderItemId, () -> refundShippingDifferenceInTransaction(orderItemId, now));
    }

    /** 주문 상품 1건 환불을 새 트랜잭션에서 하고, 실패하면 롤백 뒤 그 주문 상품 ID로 FAIL 로그를 남기고 다시 던진다 */
    private boolean runItemRefund(Long orderItemId, Supplier<Boolean> refundInTransaction) {
        try {
            return Boolean.TRUE.equals(transactionRunner.inTransaction(refundInTransaction));
        } catch (RefundFailedException e) {
            recordAutoRefundFailure(orderItemId, e.getTossCode(), e.getDetail());
            throw e;
        } catch (RuntimeException e) {
            // 내부 오류 내용(SQL 등)은 payment_log에 넣지 않고, 원인은 서버 로그로 남긴다
            log.warn("자동 환불 중 예상하지 못한 오류: orderItemId={}", orderItemId, e);
            recordAutoRefundFailure(orderItemId, REFUND_UNEXPECTED_ERROR,
                    "자동 환불 중 예상하지 못한 오류 (" + e.getClass().getSimpleName() + ")");
            throw e;
        }
    }

    private boolean refundFailedGroupBuyItemInTransaction(Long orderItemId, LocalDateTime now) {
        Long orderId = orderItemRepository.findOrderIdById(orderItemId).orElse(null);
        if (orderId == null) {
            return false;
        }
        Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null || order.getStatus() != OrderStatus.PAID) {
            return false;
        }
        OrderItem item = order.getOrderItems().stream()
                .filter(orderItem -> orderItem.getId().equals(orderItemId))
                .findFirst()
                .orElse(null);
        if (item == null || !item.isActive() || item.getGroupBuy().getStatus() != GroupBuyStatus.FAILED) {
            return false;
        }
        if (isWaitingOrGivenUp(orderItemId, now)) {
            return false;
        }

        int amount = item.getRefundableAmount();
        order.cancelItem(item);
        refund(order, amount, "공동구매 목표 인원 미달로 자동 환불", "refund-item-" + orderItemId, now);
        log.info("자동 환불 완료: orderNumber={}, orderItemId={}, amount={}", order.getOrderNumber(), orderItemId, amount);
        return true;
    }

    private boolean refundShippingDifferenceInTransaction(Long orderItemId, LocalDateTime now) {
        Long orderId = orderItemRepository.findOrderIdById(orderItemId).orElse(null);
        if (orderId == null) {
            return false;
        }
        Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null
                || (order.getStatus() != OrderStatus.PAID && order.getStatus() != OrderStatus.CONFIRMED)) {
            return false;
        }
        OrderItem item = order.getOrderItems().stream()
                .filter(orderItem -> orderItem.getId().equals(orderItemId))
                .findFirst()
                .orElse(null);
        // 잠근 뒤 다시 확인: 목표 달성 마감, 취소되지 않음, 확정 배송비보다 더 냈고 아직 돌려받지 않음
        if (item == null || !item.isActive() || item.getGroupBuy().getStatus() != GroupBuyStatus.SUCCESS
                || item.getShippingRefundAmount() != 0 || item.getShippingOverpaid() <= 0) {
            return false;
        }
        if (isWaitingOrGivenUp(orderItemId, now)) {
            return false;
        }

        int amount = item.getShippingOverpaid();
        order.refundItemShipping(item, amount);
        refund(order, orderItemId, amount, "공동구매 인원 구간 확정 배송비 차액 환불",
                "shipping-refund-item-" + orderItemId, now);
        log.info("배송비 차액 환불 완료: orderNumber={}, orderItemId={}, 낸 배송비={}, 확정 배송비={}, amount={}",
                order.getOrderNumber(), orderItemId, item.getShippingFee(), item.getGroupBuy().getFinalShippingFee(),
                amount);
        return true;
    }

    /** 이 주문 상품의 마지막 환불 실패에서 재시도 간격이 지나지 않았거나, 최대 횟수만큼 실패했는지 */
    private boolean isWaitingOrGivenUp(Long orderItemId, LocalDateTime now) {
        if (paymentLogRepository.existsByOrderItemIdAndEventAndCreatedAtAfter(orderItemId, PaymentEvent.FAIL,
                now.minus(refundRetryProperties.retryInterval()))) {
            return true; // 재시도 대기 중
        }
        return paymentLogRepository.countByOrderItemIdAndEvent(orderItemId, PaymentEvent.FAIL)
                >= refundRetryProperties.maxAttempts(); // 최대 횟수를 넘겨 사람이 처리할 상품
    }

    /**
     * 자동 환불 실패 기록 (환불 트랜잭션이 롤백된 뒤 새 트랜잭션). 주문 상품 ID를 함께 남긴다.
     * 이번 실패로 최대 횟수에 이르면 ERROR 로그를 남긴다. (error.log 파일에도 남아 사람이 확인한다)
     */
    private void recordAutoRefundFailure(Long orderItemId, String resultCode, String message) {
        transactionRunner.inNewTransactionSafely("자동 환불 실패 기록 orderItemId=" + orderItemId, () -> {
            Long orderId = orderItemRepository.findOrderIdById(orderItemId).orElse(null);
            if (orderId == null) {
                return null;
            }
            paymentLogRepository.save(PaymentLog.ofItem(orderRepository.getReferenceById(orderId), orderItemId,
                    PaymentEvent.FAIL, resultCode, message));
            long failures = paymentLogRepository.countByOrderItemIdAndEvent(orderItemId, PaymentEvent.FAIL);
            int maxAttempts = refundRetryProperties.maxAttempts();
            if (failures >= maxAttempts) {
                log.error("[자동 환불 중단] {}번 실패해 더는 자동으로 시도하지 않습니다. 토스에서 결제를 확인하고 직접 환불해야 합니다. "
                        + "orderId={}, orderItemId={}, lastCode={}", failures, orderId, orderItemId, resultCode);
            }
            return null;
        });
    }

    /** 이미 처리된 주문. 같은 paymentKey로 다시 요청한 것이면 저장된 결과를 그대로 돌려준다. */
    private PaymentConfirmResponse alreadyProcessed(Order order, String paymentKey) {
        return paymentRepository.findByOrderId(order.getId())
                .filter(payment -> payment.getPaymentKey().equals(paymentKey))
                .map(payment -> PaymentConfirmResponse.of(order, payment))
                .orElseThrow(() -> new CustomException(PaymentErrorCode.ALREADY_PROCESSED));
    }

    /** 결제한 공동구매를 장바구니에서 뺀다. (설계서: 결제 승인 시 장바구니 비움) */
    private void clearCart(Long memberId, Order order) {
        for (OrderItem item : order.getActiveItems()) {
            cartItemRepository.findByMemberIdAndGroupBuyId(memberId, item.getGroupBuy().getId())
                    .ifPresent(cartItemRepository::delete);
        }
    }

    /**
     * 결제 승인 실패 후처리 (승인 트랜잭션이 롤백된 뒤).
     * ① 새 트랜잭션: 주문을 잠그고 아직 결제 대기면 FAILED로 바꾸고 FAIL 로그를 남긴다.
     *    이후 같은 주문의 승인 요청은 PAYMENT_002로 막힌다.
     * ② 토스에서 승인됐을 수 있으면 토스 결제를 취소(보상)하고 결과를 로그로 남긴다.
     *    단, 그사이 다른 요청(새로고침 등)이 같은 paymentKey로 승인을 마쳐 결제가 저장됐다면 취소하지 않는다.
     *    취소 전에 토스 조회로 그 결제가 이 주문의 것인지 확인한다. (compensate 참고)
     */
    private void handleConfirmFailure(ConfirmAttempt attempt) {
        log.warn("결제 승인 실패: orderNumber={}, code={}, message={}",
                attempt.orderNumber, attempt.failCode, attempt.failMessage);
        Boolean compensationNeeded = transactionRunner.inNewTransactionSafely(
                "결제 승인 실패 기록 orderNumber=" + attempt.orderNumber, () -> recordConfirmFailure(attempt));
        if (compensationNeeded == null) {
            compensationNeeded = attempt.tossMayHaveApproved; // 기록에 실패해도 돈만 빠져나간 채로 두지 않는다
        }
        if (compensationNeeded) {
            CompensationResult result = compensate(attempt);
            paymentLogService.recordInNewTransaction(attempt.orderId, result.event(), result.resultCode(),
                    result.message());
        }
    }

    /** 실패 기록 (새 트랜잭션). 토스 보상 취소가 필요하면 true */
    private boolean recordConfirmFailure(ConfirmAttempt attempt) {
        Order order = orderRepository.findByIdForUpdate(attempt.orderId).orElse(null);
        if (order == null) {
            return attempt.tossMayHaveApproved;
        }
        if (order.getStatus() == OrderStatus.PENDING) {
            order.markFailed();
        }
        paymentLogRepository.save(PaymentLog.of(order, PaymentEvent.FAIL, attempt.failCode, attempt.failMessage));
        boolean approvedBySameKey = paymentRepository.findByOrderId(order.getId())
                .map(payment -> payment.getPaymentKey().equals(attempt.paymentKey))
                .orElse(false);
        return attempt.tossMayHaveApproved && !approvedBySameKey;
    }

    /**
     * 토스에서는 승인됐을 수 있는데 우리 DB는 롤백된 경우: 토스 결제를 전액 취소해서 돈만 빠져나간 채로 남지 않게 한다.
     * paymentKey는 클라이언트가 보낸 값이라, 취소 전에 토스에 조회해서 그 결제의 주문 번호(orderId)가
     * 이 주문 번호와 같을 때만 취소한다. (다른 주문의 결제 키를 넣고 보내면 그 주문의 결제가 취소되는 것을 막는다)
     * 조회가 실패하면 확인할 수 없으므로 취소하지 않고 ERROR 로그로 사람이 확인하게 한다.
     */
    private CompensationResult compensate(ConfirmAttempt attempt) {
        TossPaymentResponse found;
        try {
            found = tossPaymentsClient.getPayment(attempt.paymentKey);
        } catch (TossPaymentsException e) {
            log.error("[보상 취소 보류] 토스 결제 조회에 실패해 취소하지 않았습니다. 토스 개발자센터에서 결제를 직접 확인해야 합니다. "
                    + "orderNumber={}, code={}", attempt.orderNumber, e.getCode());
            return new CompensationResult(PaymentEvent.FAIL, COMPENSATION_LOOKUP_FAILED,
                    "자동 취소 보류: 토스 결제 조회 실패 (토스에서 결제 상태 직접 확인 필요)");
        }
        String tossOrderId = found == null ? null : found.orderId();
        if (!attempt.orderNumber.equals(tossOrderId)) {
            log.error("[보상 취소 안 함] 요청한 결제 키가 이 주문의 토스 결제가 아닙니다. orderNumber={}, tossOrderId={}",
                    attempt.orderNumber, tossOrderId);
            return new CompensationResult(PaymentEvent.FAIL, COMPENSATION_SKIPPED,
                    "자동 취소 안 함: 다른 주문의 결제 키 (토스에서 결제 상태 직접 확인 필요)");
        }
        try {
            TossPaymentResponse canceled = tossPaymentsClient.cancel(attempt.paymentKey, "주문 처리 실패로 자동 취소",
                    null, "compensate-" + attempt.orderNumber);
            return new CompensationResult(PaymentEvent.CANCEL, canceled.status(), "승인 후 주문 처리 실패로 토스 결제 자동 취소");
        } catch (TossPaymentsException e) {
            log.error("[보상 취소 실패] 토스 개발자센터에서 결제를 직접 확인해야 합니다. orderNumber={}, code={}, message={}",
                    attempt.orderNumber, e.getCode(), e.getMessage());
            return new CompensationResult(PaymentEvent.FAIL, COMPENSATION_CANCEL_FAILED,
                    "자동 취소 실패 (code=" + e.getCode() + "): " + e.getMessage());
        }
    }

    private static String approvalFailedMessage(String reason) {
        return PaymentErrorCode.APPROVAL_FAILED.getMessage() + " (" + reason + ")";
    }

    /** 토스 승인 시각(+09:00 같은 시간대 포함)을 주입받은 Clock의 시간대 LocalDateTime으로 바꾼다. */
    private LocalDateTime toLocalDateTime(OffsetDateTime time, LocalDateTime fallback) {
        return time == null ? fallback : time.atZoneSameInstant(clock.getZone()).toLocalDateTime();
    }

    /** 결제 승인 시도 상태. 승인 트랜잭션이 실패한 뒤 handleConfirmFailure에서 읽는다. */
    private static final class ConfirmAttempt {

        private final String paymentKey;
        private Long orderId;
        private String orderNumber;
        private String failCode = "UNEXPECTED_ERROR";
        private String failMessage = "결제 승인 처리 중 예상하지 못한 오류";
        /** 토스 승인을 불렀고 승인됐을 가능성이 있음 → 실패하면 토스 취소로 정리한다 */
        private boolean tossMayHaveApproved;

        private ConfirmAttempt(String paymentKey) {
            this.paymentKey = paymentKey;
        }

        /** 결제 대기 주문을 잠근 뒤 처리를 시작함 (이후 실패하면 후처리 대상) */
        private void start(Long orderId, String orderNumber) {
            this.orderId = orderId;
            this.orderNumber = orderNumber;
        }

        private boolean isStarted() {
            return orderId != null;
        }

        private void fail(String code, String message) {
            this.failCode = code;
            this.failMessage = message;
        }
    }

    private record CompensationResult(PaymentEvent event, String resultCode, String message) {
    }
}
