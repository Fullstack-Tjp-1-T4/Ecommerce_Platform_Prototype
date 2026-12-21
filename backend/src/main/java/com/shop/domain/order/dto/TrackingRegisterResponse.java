package com.shop.domain.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 운송장 일괄 등록 결과 */
public record TrackingRegisterResponse(
        @Schema(description = "이번에 등록·수정한 줄 (요청 순서)")
        List<ShipmentResponse> updated,
        @Schema(description = "배송 대상 중 운송장을 아직 넣지 않은 수 (0이면 배송 단계를 SHIPPING으로 바꿀 때)")
        long missingTrackingCount) {
}
