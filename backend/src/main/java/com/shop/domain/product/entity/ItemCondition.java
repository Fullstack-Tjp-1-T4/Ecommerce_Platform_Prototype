package com.shop.domain.product.entity;

/**
 * 상품 상태.
 * TODO: 상품 상태(신상/중고/단종)는 팀 논의 전이라 임시로 NEW/USED + Product.isDiscontinued로 나눠 둠. 확정되면 정리할 것.
 */
public enum ItemCondition {
    NEW,
    USED
}
