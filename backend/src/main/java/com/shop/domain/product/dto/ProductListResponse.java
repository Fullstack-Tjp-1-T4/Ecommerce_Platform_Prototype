package com.shop.domain.product.dto;

import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductSearchRow;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 상품 목록의 한 줄. groupBuy는 대표 공동구매(가장 최근 1건)이며, 공동구매가 없으면 null */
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
        LocalDateTime createdAt,
        ProductGroupBuySummary groupBuy
) {
    public static ProductListResponse of(ProductSearchRow row, LocalDate today) {
        Product product = row.product();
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
                product.getCreatedAt(),
                row.groupBuy() == null ? null : ProductGroupBuySummary.of(row.groupBuy(), today)
        );
    }
}
