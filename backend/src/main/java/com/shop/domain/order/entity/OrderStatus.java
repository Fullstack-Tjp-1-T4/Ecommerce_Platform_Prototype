package com.shop.domain.order.entity;

/**
 * 주문 상태 (설계서 9-3).
 * PENDING(결제 대기) → PAID(결제 완료) → CONFIRMED(구매 확정) / CANCELED(취소·환불) / FAILED(승인 실패)
 */
public enum OrderStatus {
    /** 결제 대기: 주문만 만들고 아직 결제 승인 전 */
    PENDING,
    /** 결제 완료: 토스 승인이 끝나 공동구매에 참여한 상태 */
    PAID,
    /** 구매 확정: 배송 완료 뒤 구매자가 확정했거나, 배송 완료 7일 뒤 스케줄러가 자동 확정 */
    CONFIRMED,
    /** 취소·환불: 구매자 취소 또는 공동구매 실패로 남은 금액 전부 환불 */
    CANCELED,
    /** 승인 실패: 금액 불일치·수량 부족·마감·토스 승인 거절 등으로 결제하지 못한 주문 (다시 결제하려면 주문을 새로 만든다) */
    FAILED
}
