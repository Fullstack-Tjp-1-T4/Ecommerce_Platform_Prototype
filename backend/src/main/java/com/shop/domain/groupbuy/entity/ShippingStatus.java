package com.shop.domain.groupbuy.entity;

/**
 * 공동구매 배송 단계. 목표 달성(SUCCESS)한 공동구매만 NONE → READY → SHIPPING → DELIVERED 순서로 한 단계씩 바뀐다.
 * 단계 변경은 백엔드C의 관리자 API(PATCH /api/admin/group-buys/{groupBuyId}/shipping-status)가 한다.
 * isNextOf가 선언 순서로 다음 단계를 판단하므로 값의 순서를 바꾸지 말 것.
 */
public enum ShippingStatus {
    /** 배송 전 (기본값) */
    NONE,
    /** 배송 준비 중 */
    READY,
    /** 배송 중 */
    SHIPPING,
    /** 배송 완료 (delivered_at 기록. 구매 확정 가능, 7일 뒤 자동 구매 확정) */
    DELIVERED;

    /** 이 단계가 current의 바로 다음 단계인지 */
    public boolean isNextOf(ShippingStatus current) {
        return current != null && ordinal() == current.ordinal() + 1;
    }
}
