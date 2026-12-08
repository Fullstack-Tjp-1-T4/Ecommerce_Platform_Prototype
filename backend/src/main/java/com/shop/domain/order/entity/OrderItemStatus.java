package com.shop.domain.order.entity;

/**
 * 주문 상품 상태.
 * 장바구니 주문에는 공동구매가 여러 개 들어 있어서, 그중 하나만 실패(FAILED)해도 그 줄만 환불해야 한다.
 * 그래서 환불 여부를 주문 상품 단위로 기록한다. (12장 C23: 백엔드B와 확정 필요)
 */
public enum OrderItemStatus {
    /** 주문됨 (결제 대기·결제 완료·구매 확정 주문의 기본 상태) */
    ORDERED,
    /** 취소·환불됨 */
    CANCELED
}
