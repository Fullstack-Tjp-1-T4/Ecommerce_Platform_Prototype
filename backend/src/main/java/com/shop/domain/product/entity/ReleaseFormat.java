package com.shop.domain.product.entity;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Objects;

/**
 * 외부 음반의 형식 한 줄 (Discogs formats[] 한 항목, CC0 데이터). 가격 계산용 MediaInfo를 만들 때 쓴다.
 *
 * @param name         형식 이름 (예: Vinyl, CD, Cassette, Box Set)
 * @param quantity     장수 (모르면 1)
 * @param descriptions 설명 (예: LP, Album, Limited Edition)
 * @param text         자유 입력 설명 (예: Red Marbled). 없으면 null
 */
public record ReleaseFormat(
        @Schema(description = "형식 이름", example = "Vinyl")
        String name,
        @Schema(description = "장수", example = "2")
        int quantity,
        @Schema(description = "형식 설명", example = "[\"LP\", \"Album\", \"Limited Edition\"]")
        List<String> descriptions,
        @Schema(description = "자유 입력 설명 (색 등)", example = "Red Marbled", nullable = true)
        String text
) {
    public ReleaseFormat {
        descriptions = descriptions == null ? List.of() : descriptions.stream().filter(Objects::nonNull).toList();
        if (quantity < 1) {
            quantity = 1;
        }
    }
}
