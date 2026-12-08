package com.shop.domain.order.dto;

import com.shop.domain.groupbuy.entity.ShippingStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** 배송 단계 변경 요청 (관리자) */
public record ShippingStatusUpdateRequest(
        @Schema(description = "바꿀 배송 단계. 지금 단계의 바로 다음 단계만 가능 (NONE → READY → SHIPPING → DELIVERED)",
                example = "READY")
        @NotNull(message = "shippingStatus를 입력해 주세요.")
        ShippingStatus shippingStatus) {
}
