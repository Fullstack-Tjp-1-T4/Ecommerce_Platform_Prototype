package com.shop.domain.review.dto;

import com.shop.domain.review.entity.ReviewImage;
import io.swagger.v3.oas.annotations.media.Schema;

/** 리뷰 사진 한 장 */
public record ReviewImageResponse(
        @Schema(description = "사진 ID. 사진 삭제(DELETE /api/reviews/{reviewId}/images/{imageId})에 쓴다", example = "31")
        Long imageId,
        @Schema(description = "사진 주소 (/uploads/reviews/{reviewId}/{UUID}.jpg 형태의 상대 경로)",
                example = "/uploads/reviews/12/550e8400-e29b-41d4-a716-446655440000.jpg")
        String imageUrl,
        @Schema(description = "순서 (1부터, 작을수록 앞). 지워도 남은 사진의 번호는 바뀌지 않는다", example = "1")
        int sortOrder
) {
    public static ReviewImageResponse from(ReviewImage image) {
        return new ReviewImageResponse(image.getId(), image.getImageUrl(), image.getSortOrder());
    }
}
