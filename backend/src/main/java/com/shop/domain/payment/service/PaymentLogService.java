package com.shop.domain.payment.service;

import com.shop.domain.order.entity.Order;
import com.shop.domain.order.repository.OrderRepository;
import com.shop.domain.payment.entity.PaymentEvent;
import com.shop.domain.payment.entity.PaymentLog;
import com.shop.domain.payment.repository.PaymentLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 결제 로그(payment_log) 기록. 성공이든 실패든 남긴다. (설계서 9-3)
 * - 성공 기록: 지금 트랜잭션에서 저장 → 주문·결제 변경과 함께 커밋된다.
 * - 실패 기록: 실패한 트랜잭션이 끝난 뒤 새 트랜잭션으로 저장 → 롤백돼도 남는다. (TransactionRunner 주석 참고)
 */
@Service
@RequiredArgsConstructor
public class PaymentLogService {

    private final PaymentLogRepository paymentLogRepository;
    private final OrderRepository orderRepository;
    private final TransactionRunner transactionRunner;

    /** 지금 트랜잭션에서 기록 */
    public void record(Order order, PaymentEvent event, String resultCode, String message) {
        paymentLogRepository.save(PaymentLog.of(order, event, resultCode, message));
    }

    /** 새 트랜잭션으로 바로 기록 (실패한 트랜잭션이 끝난 뒤에 부른다). 기록이 실패해도 예외를 던지지 않는다. */
    public void recordInNewTransaction(Long orderId, PaymentEvent event, String resultCode, String message) {
        transactionRunner.inNewTransactionSafely("payment_log 기록 orderId=" + orderId + ", event=" + event,
                () -> paymentLogRepository.save(
                        PaymentLog.of(orderRepository.getReferenceById(orderId), event, resultCode, message)));
    }
}
