package com.shop.domain.product.dto;

import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.entity.ProductImage;
import io.swagger.v3.oas.annotations.media.Schema;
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
        @Schema(description = "대표 공동구매 (가장 최근 1건, 상품 목록 카드와 같은 형식). 공동구매가 없으면 null")
        ProductGroupBuySummary groupBuy,
        ItemCondition itemCondition,
        boolean discontinued,
        BigDecimal avgRating,
        int reviewCount,
        @Schema(description = "평점 분포: 5점부터 1점까지 항상 5칸")
        List<RatingCountResponse> ratingDistribution,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        @Schema(description = "외부 상품 출처 (예: discogs). 직접 등록한 상품은 null. "
                + "값이 있으면 화면에 \"Data provided by Discogs.\" 출처 링크(externalUrl)를 보여 준다", nullable = true)
        String externalSource,
        @Schema(description = "외부 상품 페이지 주소 (출처 링크, nofollow 없이). 직접 등록한 상품은 null", nullable = true)
        String externalUrl
) {
    public static ProductDetailResponse of(Product product, List<ProductImage> images,
                                           ProductGroupBuySummary groupBuy,
                                           List<RatingCountResponse> ratingDistribution) {
        return new ProductDetailResponse(
                product.getId(),
                product.getCategory().getId(),
                product.getCategory().getName(),
                product.getName(),
                product.getDescription(),
                product.getThumbnailUrl(),
                images.stream().map(ProductImageResponse::from).toList(),
                groupBuy,
                product.getItemCondition(),
                product.isDiscontinued(),
                product.getAvgRating(),
                product.getReviewCount(),
                ratingDistribution,
                product.getCreatedAt(),
                product.getUpdatedAt(),
                product.getExternalSource(),
                product.getExternalUrl()
        );
    }
}
