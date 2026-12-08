package com.shop.domain.payment.entity;

/** 결제 로그 이벤트 */
public enum PaymentEvent {
    /** 결제 요청 (주문 생성, 결제 대기) */
    REQUEST,
    /** 결제 승인 */
    APPROVE,
    /** 실패 (금액 불일치·수량 부족·토스 승인 거절·환불 실패 등) */
    FAIL,
    /** 취소·환불 */
    CANCEL
}
