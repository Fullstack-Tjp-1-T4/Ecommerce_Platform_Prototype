package com.shop.domain.product.dto;

import com.shop.domain.product.entity.ItemCondition;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 상품 등록 요청 (관리자). 단종 여부는 false로 시작하고, 평점·리뷰 수는 리뷰에서 자동 갱신된다. */
public record ProductCreateRequest(
        @Schema(example = "1")
        @NotNull(message = "카테고리를 선택해 주세요.")
        Long categoryId,

        @Schema(example = "건담 RX-78 한정판")
        @NotNull(message = "상품 이름을 입력해 주세요.")
        @Size(min = 1, max = 100, message = "상품 이름은 1~100자로 입력해 주세요.")
        @Pattern(regexp = ".*\\S.*", message = "상품 이름은 공백만으로 만들 수 없습니다.")
        String name,

        @Schema(example = "일본 한정 건프라입니다.", description = "선택. 비우면 없음")
        @Size(max = 5000, message = "상품 설명은 5000자 이하로 입력해 주세요.")
        String description,

        @Schema(example = "https://example.com/images/gundam.jpg", description = "선택. 비우면 없음")
        @Size(max = 500, message = "썸네일 URL은 500자 이하로 입력해 주세요.")
        String thumbnailUrl,

        @Schema(example = "NEW", description = "상품 상태: NEW(신상) / USED(중고)")
        @NotNull(message = "상품 상태를 선택해 주세요.")
        ItemCondition itemCondition
) {
}
