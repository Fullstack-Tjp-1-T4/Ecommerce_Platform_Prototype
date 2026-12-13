package com.shop.domain.external.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 외부 상품 검색 결과 한 페이지.
 * 외부 API가 준 항목 중 디지털 형식·이미지 없음 등은 빠지므로 content 수는 size보다 적을 수 있다.
 * 항목의 저장·노출 규칙은 ExternalProductSummary 참고.
 */
public record ExternalProductSearchResult(
        @Schema(description = "외부 소스 이름", example = "discogs")
        String source,
        List<ExternalProductSummary> content,
        @Schema(description = "페이지 (0부터)", example = "0")
        int page,
        @Schema(description = "외부 API에 요청한 페이지 크기", example = "20")
        int size,
        @Schema(description = "외부 API 기준 전체 페이지 수 (거르기 전)", example = "42")
        int totalPages,
        boolean hasNext,
        @Schema(description = "이 페이지에서 걸러진 항목 수 (디지털·지원하지 않는 형식·이미지 없음)", example = "3")
        int excludedCount
) {
}
