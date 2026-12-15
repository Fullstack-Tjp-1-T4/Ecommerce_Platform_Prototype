package com.shop.domain.external.dto;

import com.shop.domain.product.entity.ItemCondition;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 외부 상품 가져오기 요청. 상품명·형식 등은 서버가 외부 API에서 다시 읽으므로 받지 않는다.
 */
public record ExternalProductImportRequest(
        @Schema(example = "6", description = "카테고리 (예: 음반·미디어)")
        @NotNull(message = "카테고리를 선택해 주세요.")
        Long categoryId,

        @Schema(example = "NEW", description = "상품 상태: NEW(신상, 기본) / USED(중고)")
        ItemCondition itemCondition,

        @Schema(example = "1997년 미국 초판 LP입니다.",
                description = "선택. 비우면 \"형식 / 레이블 / 연도\"로 자동 작성")
        @Size(max = 5000, message = "상품 설명은 5000자 이하로 입력해 주세요.")
        String description
) {
    public ItemCondition itemConditionOrDefault() {
        return itemCondition == null ? ItemCondition.NEW : itemCondition;
    }
}
