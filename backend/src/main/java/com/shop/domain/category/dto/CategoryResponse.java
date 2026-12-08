package com.shop.domain.category.dto;

import com.shop.domain.category.entity.Category;

/** 카테고리 한 줄 (메인 화면 카테고리 칩, 상품 목록 필터용) */
public record CategoryResponse(
        Long categoryId,
        String name
) {
    public static CategoryResponse from(Category category) {
        return new CategoryResponse(category.getId(), category.getName());
    }
}
