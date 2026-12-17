package com.shop.domain.review.dto;

import com.shop.domain.product.entity.Product;
import com.shop.domain.review.entity.Review;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/**
 * 내 리뷰 목록 한 줄 (마이페이지 "작성한 리뷰"). 리뷰 필드 이름은 ReviewResponse와 같고,
 * 상품 필드 이름은 주문·공동구매 응답(productName · thumbnailUrl)과 같다.
 * product는 조회 쿼리에서 fetch join으로 함께 가져온 값이어야 한다 (N+1 방지).
 */
public record MyReviewResponse(
        Long reviewId,
        @Schema(description = "주문 상품 ID. 마이페이지 참여 내역(주문 상품)과 리뷰를 연결할 때 쓴다")
        Long orderItemId,
        Long productId,
        String productName,
        @Schema(description = "상품 대표 이미지 URL (없으면 null)")
        String thumbnailUrl,
        int rating,
        String content,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static MyReviewResponse from(Review review) {
        Product product = review.getProduct();
        return new MyReviewResponse(
                review.getId(),
                review.getOrderItemId(),
                product.getId(),
                product.getName(),
                product.getThumbnailUrl(),
                review.getRating(),
                review.getContent(),
                review.getCreatedAt(),
                review.getUpdatedAt()
        );
    }
}
