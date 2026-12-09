package com.shop.domain.product.dto;

import com.shop.domain.product.entity.ItemCondition;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 상품 수정 요청 (관리자). 바꿀 값만 보낸다. null이거나 빠진 값은 바뀌지 않는다.
 * description·thumbnailUrl은 빈 문자열("")을 보내면 값을 지운다.
 */
public record ProductUpdateRequest(
        @Schema(example = "2")
        Long categoryId,

        @Schema(example = "건담 RX-78 한정판 (재입고)")
        @Size(min = 1, max = 100, message = "상품 이름은 1~100자로 입력해 주세요.")
        @Pattern(regexp = ".*\\S.*", message = "상품 이름은 공백만으로 만들 수 없습니다.")
        String name,

        @Schema(example = "설명을 고쳤습니다.", description = "빈 문자열(\"\")이면 설명을 지움")
        @Size(max = 5000, message = "상품 설명은 5000자 이하로 입력해 주세요.")
        String description,

        @Schema(example = "https://example.com/images/gundam-v2.jpg", description = "빈 문자열(\"\")이면 썸네일을 지움")
        @Size(max = 500, message = "썸네일 URL은 500자 이하로 입력해 주세요.")
        String thumbnailUrl,

        @Schema(example = "USED", description = "상품 상태: NEW(신상) / USED(중고)")
        ItemCondition itemCondition,

        @Schema(example = "true", description = "true: 단종 처리 / false: 판매 재개")
        Boolean discontinued
) {
}
