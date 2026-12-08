package com.shop.domain.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** 주문 항목 (공동구매 1개와 수량) */
public record OrderItemRequest(
        @Schema(description = "공동구매 ID", example = "1")
        @NotNull(message = "groupBuyId를 입력해 주세요.")
        Long groupBuyId,

        @Schema(description = "수량 (남은 수량 이하)", example = "1")
        @NotNull(message = "수량을 입력해 주세요.")
        @Min(value = 1, message = "수량은 1개 이상이어야 합니다.")
        Integer quantity) {
}
