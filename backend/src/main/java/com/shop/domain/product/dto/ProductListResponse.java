package com.shop.domain.product.dto;

import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 상품 목록의 한 줄 */
public record ProductListResponse(
        Long productId,
        Long categoryId,
        String categoryName,
        String name,
        String thumbnailUrl,
        ItemCondition itemCondition,
        boolean discontinued,
        BigDecimal avgRating,
        int reviewCount,
        LocalDateTime createdAt
) {
    public static ProductListResponse from(Product product) {
        return new ProductListResponse(
                product.getId(),
                product.getCategory().getId(),
                product.getCategory().getName(),
                product.getName(),
                product.getThumbnailUrl(),
                product.getItemCondition(),
                product.isDiscontinued(),
                product.getAvgRating(),
                product.getReviewCount(),
                product.getCreatedAt()
        );
    }
}
