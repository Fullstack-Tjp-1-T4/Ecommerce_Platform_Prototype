package com.shop.domain.product.dto;

/** 상품 목록 정렬 기준 (모든 정렬은 같으면 상품 id 큰 순) */
public enum ProductSortType {
    /** 최신순 (상품 id 큰 순) */
    LATEST,
    /** 모집률순 (대표 공동구매의 참여 인원 / 목표 인원 큰 순, 공동구매 없는 상품은 맨 뒤) */
    ACHIEVEMENT_RATE,
    /** 마감 임박순 (대표 공동구매의 마감일 빠른 순. 마감 시각이 지난 것은 그 뒤, 공동구매 없는 상품은 맨 뒤) */
    DEADLINE,
    /** 남은 수량순 (진행 중 → 끝남(마감 지남·품절) → 공동구매 없음 묶음 순, 묶음 안에서는 남은 수량 적은 순) */
    REMAINING,
    /** 평점순 (평균 평점 높은 순, 같으면 리뷰 수 많은 순) */
    RATING
}
