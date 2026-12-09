package com.shop.domain.product.dto;

import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.entity.ProductImage;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** 상품 상세 (이미지는 sort_order 순) */
public record ProductDetailResponse(
        Long productId,
        Long categoryId,
        String categoryName,
        String name,
        String description,
        String thumbnailUrl,
        List<ProductImageResponse> images,
        ItemCondition itemCondition,
        boolean discontinued,
        BigDecimal avgRating,
        int reviewCount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static ProductDetailResponse of(Product product, List<ProductImage> images) {
        return new ProductDetailResponse(
                product.getId(),
                product.getCategory().getId(),
                product.getCategory().getName(),
                product.getName(),
                product.getDescription(),
                product.getThumbnailUrl(),
                images.stream().map(ProductImageResponse::from).toList(),
                product.getItemCondition(),
                product.isDiscontinued(),
                product.getAvgRating(),
                product.getReviewCount(),
                product.getCreatedAt(),
                product.getUpdatedAt()
        );
    }
}
