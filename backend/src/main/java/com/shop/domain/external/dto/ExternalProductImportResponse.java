package com.shop.domain.external.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 외부 상품 가져오기 결과. 다음 단계: 이미지 업로드 → 공동구매 등록(originCountry 사용) */
public record ExternalProductImportResponse(
        @Schema(description = "등록된 상품 ID", example = "12")
        Long productId,
        @Schema(description = "등록된 상품명 \"아티스트 - 앨범\"", example = "Cage - Radiohead")
        String name,
        @Schema(description = "공동구매 등록 때 원산지(originCountry)로 쓸 한글 국가명 (모르면 null)", example = "미국",
                nullable = true)
        String originCountry,
        @Schema(description = "외부 소스", example = "discogs")
        String externalSource,
        @Schema(description = "외부 상품 ID", example = "104277")
        String externalId
) {
}
