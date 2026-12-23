package com.shop.domain.product.dto;

import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.product.entity.ItemCondition;

/**
 * 상품 목록 검색 조건. null인 조건은 적용하지 않는다.
 * keyword·country는 앞뒤 공백을 지우고, 비어 있으면 null로 바꾼다. sortBy가 null이면 LATEST.
 * shippingRegion은 null·DOMESTIC이면 조건 없음, REMOTE면 제주·도서산간 배송 가능인 것만.
 */
public record ProductSearchCondition(
        String keyword,
        Long categoryId,
        String country,
        ItemCondition itemCondition,
        Boolean discontinued,
        GroupBuyStatus groupBuyStatus,
        ProductSortType sortBy,
        ShippingRegion shippingRegion
) {
    public ProductSearchCondition {
        keyword = (keyword == null || keyword.isBlank()) ? null : keyword.trim();
        country = (country == null || country.isBlank()) ? null : country.trim();
        sortBy = (sortBy == null) ? ProductSortType.LATEST : sortBy;
    }
}
