package com.shop.domain.product.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 원산지 한 줄 (상품 목록 원산지 필터, 관리자 공동구매 등록 원산지 추천용) */
@Schema(description = "원산지와 그 원산지 상품 수")
public record OriginCountryResponse(
        @Schema(description = "원산지 이름. 상품 목록 필터에 ?country={name}으로 그대로 쓴다. "
                + "앞뒤 공백·대소문자만 다른 값은 하나로 합치고, 가장 많이 쓰인 표기로 보여 준다", example = "일본")
        String name,

        @Schema(description = "이 원산지 상품 수. 상품의 가장 최근 공동구매 원산지 기준이며 공동구매 상태(모집 중·성공·실패)는 따지지 않는다. "
                + "GET /api/products?country={name}의 totalElements와 같다", example = "3")
        long productCount
) {
}
