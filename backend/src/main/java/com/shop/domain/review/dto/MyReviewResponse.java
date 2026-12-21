package com.shop.domain.review.dto;

import com.shop.domain.product.entity.Product;
import com.shop.domain.review.entity.Review;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;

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
        LocalDateTime updatedAt,
        @Schema(description = "배송비 절감 인증 금액 (원) = 혼자 살 때 배송비 - 실제 부담 배송비. 확정 배송비 기준이라 차액 환불 전후 같은 값이고, "
                + "수량과 상관없이 1인 1회 기준. 음수면 0. 모집 중(확정 전)이면 예상값이지만 리뷰는 구매 확정 후에 쓰므로 보통 확정 값이다. "
                + "주문 상품을 찾을 수 없거나 취소·실패한 주문 상품이면 null (화면에서 숨김)",
                nullable = true, example = "29000")
        Integer savingAmount,
        @Schema(description = "리뷰 사진 주소 목록 (sortOrder 순, 화면 표시용). 사진이 없으면 빈 배열 []. "
                + "/uploads/... 상대 경로라 API 주소를 앞에 붙여 쓴다",
                example = "[\"/uploads/reviews/12/550e8400-e29b-41d4-a716-446655440000.jpg\"]")
        List<String> imageUrls,
        @Schema(description = "리뷰 사진 목록 (imageUrls와 같은 순서, imageId 포함). 수정 화면에서 지울 사진을 고를 때 쓴다. 없으면 []")
        List<ReviewImageResponse> images
) {
    /**
     * savingAmount는 OrderService.getSavingAmounts로, images는 ReviewImageService.getImages로 한 번에 구한 값.
     * (절감액이 없으면 null, 사진이 없으면 빈 목록)
     */
    public static MyReviewResponse from(Review review, Integer savingAmount, List<ReviewImageResponse> images) {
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
                review.getUpdatedAt(),
                savingAmount,
                images.stream().map(ReviewImageResponse::imageUrl).toList(),
                images
        );
    }
}
