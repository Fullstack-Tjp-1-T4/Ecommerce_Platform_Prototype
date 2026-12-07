package com.shop.domain.groupbuy.entity;

/** 공동구매 진행 상태 */
public enum GroupBuyStatus {
    /** 모집 중 */
    OPEN,
    /** 목표 인원 달성 */
    SUCCESS,
    /** 목표 인원 미달로 실패 */
    FAILED
}
