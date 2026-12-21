package com.shop.domain.order.dto;

import com.shop.global.response.PageResponse;
import io.swagger.v3.oas.annotations.media.Schema;

/** 공동구매의 배송 대상 목록 (관리자 운송장 입력 화면) */
public record ShipmentListResponse(
        @Schema(description = "배송 대상 중 운송장을 아직 넣지 않은 수 (전체 기준, 0이면 배송 단계를 SHIPPING으로 바꿀 때)")
        long missingTrackingCount,
        PageResponse<ShipmentResponse> shipments) {
}
