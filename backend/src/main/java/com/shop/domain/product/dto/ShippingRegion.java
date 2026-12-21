package com.shop.domain.product.dto;

/**
 * 상품 목록 배송지 필터 (shippingRegion).
 * DOMESTIC = 조건 없음(전체, 기본 배송지는 모든 공동구매가 가능), REMOTE = 대표 공동구매가 제주·도서산간 배송 가능인 상품만.
 */
public enum ShippingRegion {
    DOMESTIC,
    REMOTE
}
