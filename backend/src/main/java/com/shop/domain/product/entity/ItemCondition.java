package com.shop.domain.product.entity;

/**
 * 상품 상태: 신상(NEW) / 중고(USED).
 * 단종 여부는 신상·중고와 겹칠 수 있어(예: 중고 단종품) Product.isDiscontinued로 따로 둔다. (백엔드B 결정, Swagger로 공유)
 */
public enum ItemCondition {
    /** 신상 */
    NEW,
    /** 중고 */
    USED
}
