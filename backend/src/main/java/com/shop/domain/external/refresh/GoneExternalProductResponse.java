package com.shop.domain.external.refresh;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 외부(Discogs)에서 없어져 판매 중단한 상품 한 줄. 공동구매는 건드리지 않았으므로 OPEN 공동구매 수를 함께 준다 */
public record GoneExternalProductResponse(
        @Schema(example = "21") Long productId,
        @Schema(example = "Cage - Radiohead") String name,
        @Schema(example = "discogs") String externalSource,
        @Schema(example = "104277") String externalId,
        @Schema(description = "판매 중단 여부 (GONE 처리 때 true로 바꿈, 관리자가 다시 바꿀 수 있음)", example = "true")
        boolean discontinued,
        @Schema(description = "외부에서 없어졌다고 판단한 시각") LocalDateTime goneAt,
        @Schema(description = "이 상품의 OPEN 공동구매 수 (0보다 크면 처리 필요)", example = "1") long openGroupBuyCount
) {
}
