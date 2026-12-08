package com.shop.domain.payment.entity;

import com.shop.domain.order.entity.Order;
import com.shop.global.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 결제 (테이블: payment). 토스 결제 승인 결과를 주문 1건당 1개 저장한다.
 * order_id·payment_key가 UNIQUE라서 같은 결제가 두 번 저장되지 않는다.
 */
@Getter
@Entity
@Table(name = "payment")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment extends BaseTimeEntity {

    private static final int METHOD_MAX_LENGTH = 30;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "payment_id")
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private Order order;

    /** 토스 결제 키 (취소·조회할 때 필요) */
    @Column(name = "payment_key", nullable = false, unique = true, length = 200)
    private String paymentKey;

    /** 승인 금액 (원) */
    @Column(nullable = false)
    private int amount;

    /** 결제수단 (토스 응답 그대로. 예: 카드, 간편결제, 계좌이체) */
    @Column(length = METHOD_MAX_LENGTH)
    private String method;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "approved_at", nullable = false)
    private LocalDateTime approvedAt;

    /** 마지막으로 취소(환불)한 시각 */
    @Column(name = "canceled_at")
    private LocalDateTime canceledAt;

    private Payment(Order order, String paymentKey, int amount, String method, LocalDateTime approvedAt) {
        this.order = order;
        this.paymentKey = paymentKey;
        this.amount = amount;
        this.method = method != null && method.length() > METHOD_MAX_LENGTH
                ? method.substring(0, METHOD_MAX_LENGTH) : method;
        this.status = PaymentStatus.DONE;
        this.approvedAt = approvedAt;
    }

    /** 승인 완료 결제 */
    public static Payment approve(Order order, String paymentKey, int amount, String method,
                                  LocalDateTime approvedAt) {
        return new Payment(order, paymentKey, amount, method, approvedAt);
    }

    /** 환불 반영. 남은 결제 금액이 0이면 CANCELED(전액 취소), 아니면 PARTIAL_CANCELED(부분 취소) */
    public void cancel(int remainingAmount, LocalDateTime now) {
        this.status = remainingAmount <= 0 ? PaymentStatus.CANCELED : PaymentStatus.PARTIAL_CANCELED;
        this.canceledAt = now;
    }
}
