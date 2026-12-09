package com.shop.domain.review.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ReviewUpdateRequest(
        @Schema(example = "4", description = "평점 1~5")
        @NotNull(message = "평점을 입력해 주세요.")
        @Min(value = 1, message = "평점은 1~5 사이로 입력해 주세요.")
        @Max(value = 5, message = "평점은 1~5 사이로 입력해 주세요.")
        Integer rating,

        @Schema(example = "다시 써 보니 조금 아쉬워요.")
        @NotBlank(message = "리뷰 내용을 입력해 주세요.")
        @Size(max = 1000, message = "리뷰는 1000자 이하로 입력해 주세요.")
        String content
) {
}
