package com.shop.domain.cart.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CartItemAddRequest(
        @Schema(example = "1")
        @NotNull(message = "공동구매를 선택해 주세요.")
        Long groupBuyId,

        @Schema(example = "1")
        @NotNull(message = "수량을 입력해 주세요.")
        @Positive(message = "수량은 1개 이상이어야 합니다.")
        Integer quantity
) {
}
