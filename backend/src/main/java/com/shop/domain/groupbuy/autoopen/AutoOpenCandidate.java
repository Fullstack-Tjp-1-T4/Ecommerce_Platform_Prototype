package com.shop.domain.groupbuy.autoopen;

/** 공동구매 자동 오픈 대상 상품 (원산지는 자동 가져오기 때 저장한 한글 국가명, 없으면 null) */
public record AutoOpenCandidate(Long productId, String originCountry) {
}
