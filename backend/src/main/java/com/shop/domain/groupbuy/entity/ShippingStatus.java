package com.shop.domain.groupbuy.entity;

/**
 * 공동구매 배송 단계.
 * TODO: 배송 단계는 백엔드C(주문·배송) 담당. 실제 단계 값은 백엔드C와 맞춘 뒤 추가할 것. 지금은 NONE만 둔다.
 */
public enum ShippingStatus {
    /** 배송 전 (기본값) */
    NONE
}
