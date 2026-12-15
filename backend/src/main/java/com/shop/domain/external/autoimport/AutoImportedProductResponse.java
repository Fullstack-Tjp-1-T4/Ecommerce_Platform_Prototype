package com.shop.domain.external.autoimport;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 스케줄러가 자동으로 가져온 상품 한 줄 (공동구매는 아직 없을 수 있다) */
public record AutoImportedProductResponse(
        @Schema(example = "21") Long productId,
        @Schema(example = "Cage - Radiohead") String name,
        @Schema(description = "자동으로 만든 커버 이미지 (Discogs 이미지 아님)", example = "/uploads/products/21/....png")
        String thumbnailUrl,
        @Schema(example = "discogs") String externalSource,
        @Schema(example = "104277") String externalId,
        @Schema(description = "출처 표시 링크", example = "https://www.discogs.com/release/104277-Cage-Radiohead")
        String externalUrl,
        @Schema(description = "가져올 때의 한글 원산지 (공동구매 originCountry용, 없으면 null)", example = "일본",
                nullable = true)
        String originCountry,
        @Schema(description = "자동 가져온 시각") LocalDateTime importedAt
) {
}
