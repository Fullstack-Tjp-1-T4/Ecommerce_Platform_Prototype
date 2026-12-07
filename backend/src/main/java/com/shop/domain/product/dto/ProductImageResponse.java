package com.shop.domain.product.dto;

import com.shop.domain.product.entity.ProductImage;

public record ProductImageResponse(
        Long imageId,
        String imageUrl,
        int sortOrder
) {
    public static ProductImageResponse from(ProductImage image) {
        return new ProductImageResponse(image.getId(), image.getImageUrl(), image.getSortOrder());
    }
}
