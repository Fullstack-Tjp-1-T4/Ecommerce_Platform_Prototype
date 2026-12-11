package com.shop.domain.payment.entity;

import com.shop.domain.order.entity.Order;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 결제 로그 (테이블: payment_log). 결제 요청·승인·실패·취소를 성공/실패와 상관없이 남긴다.
 * 쌓기만 하는 테이블이라 updated_at 없이 created_at만 기록한다.
 */
@Getter
@Entity
@Table(name = "payment_log",
        indexes = @Index(name = "idx_payment_log_order_item_event", columnList = "order_item_id, event"))
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentLog {

    private static final int RESULT_CODE_MAX_LENGTH = 50;
    private static final int MESSAGE_MAX_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "log_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private PaymentEvent event;

    /** 결과 코드 (토스 결제 상태·토스 에러 코드 또는 우리 에러 코드) */
    @Column(name = "result_code", length = RESULT_CODE_MAX_LENGTH)
    private String resultCode;

    @Column(length = MESSAGE_MAX_LENGTH)
    private String message;

    /**
     * 주문 상품 1줄에 대한 기록일 때 그 주문 상품 ID (공동구매 실패 자동 환불). 주문 전체 기록이면 null.
     * 자동 환불 재시도 간격·횟수를 주문 상품 단위로 세는 데 쓴다. 쌓기만 하는 로그라 FK는 걸지 않는다.
     */
    @Column(name = "order_item_id")
    private Long orderItemId;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private PaymentLog(Order order, Long orderItemId, PaymentEvent event, String resultCode, String message) {
        this.order = order;
        this.orderItemId = orderItemId;
        this.event = event;
        this.resultCode = cut(resultCode, RESULT_CODE_MAX_LENGTH);
        this.message = cut(message, MESSAGE_MAX_LENGTH);
    }

    public static PaymentLog of(Order order, PaymentEvent event, String resultCode, String message) {
        return new PaymentLog(order, null, event, resultCode, message);
    }

    /** 주문 상품 1줄에 대한 기록 (공동구매 실패 자동 환불) */
    public static PaymentLog ofItem(Order order, Long orderItemId, PaymentEvent event, String resultCode,
                                    String message) {
        return new PaymentLog(order, orderItemId, event, resultCode, message);
    }

    private static String cut(String value, int maxLength) {
        return value != null && value.length() > maxLength ? value.substring(0, maxLength) : value;
    }
}
