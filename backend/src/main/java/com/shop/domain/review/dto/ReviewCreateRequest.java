package com.shop.domain.review.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ReviewCreateRequest(
        @Schema(example = "1", description = "구매 확정된 본인 주문 상품 ID")
        @NotNull(message = "주문 상품을 선택해 주세요.")
        Long orderItemId,

        @Schema(example = "1")
        @NotNull(message = "상품을 선택해 주세요.")
        Long productId,

        @Schema(example = "5", description = "평점 1~5")
        @NotNull(message = "평점을 입력해 주세요.")
        @Min(value = 1, message = "평점은 1~5 사이로 입력해 주세요.")
        @Max(value = 5, message = "평점은 1~5 사이로 입력해 주세요.")
        Integer rating,

        @Schema(example = "배송비를 나눠 내서 저렴하게 샀어요.")
        @NotBlank(message = "리뷰 내용을 입력해 주세요.")
        @Size(max = 1000, message = "리뷰는 1000자 이하로 입력해 주세요.")
        String content
) {
}
