package com.shop.domain.payment.entity;

/** 결제 상태 (토스 결제 상태 이름과 맞춤) */
public enum PaymentStatus {
    /** 승인 완료 */
    DONE,
    /** 일부 환불 (장바구니 주문 중 실패한 공동구매만 환불한 경우) */
    PARTIAL_CANCELED,
    /** 전액 취소·환불 */
    CANCELED
}
