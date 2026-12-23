package com.shop.domain.product.repository;

/**
 * 원산지별 상품 수 (DB에서 원산지 값 그대로 묶어 센 한 줄).
 * 상품의 대표 공동구매(가장 최근 1건) 원산지 기준이다. 공백·대소문자 정리 전 값이라 OriginCountryMerger가 다시 합친다.
 */
public record OriginCountryCount(String originCountry, long productCount) {
}
