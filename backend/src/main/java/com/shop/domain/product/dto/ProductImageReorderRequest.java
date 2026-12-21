package com.shop.domain.product.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/** 상품 사진 순서 변경: 이 상품의 사진 imageId 전체를 원하는 순서대로 (첫 번째가 대표 사진 후보) */
public record ProductImageReorderRequest(
        @Schema(description = "이 상품의 사진 imageId 전체를 원하는 순서대로. 빠지거나 중복되면 안 됩니다.",
                example = "[15, 12, 13]")
        @NotEmpty(message = "사진 순서를 1개 이상 보내 주세요.")
        List<@NotNull(message = "imageId가 비어 있습니다.") Long> imageIds
) {
}
