package com.shop.domain.order.controller;

import com.shop.domain.order.dto.ShippingStatusResponse;
import com.shop.domain.order.dto.ShippingStatusUpdateRequest;
import com.shop.domain.order.service.GroupBuyStatusService;
import com.shop.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 배송 단계 변경 (12장 C31 제안). /api/admin/** 는 ADMIN만 호출할 수 있다. */
@Tag(name = "Admin - Shipping", description = "관리자 공동구매 배송 단계 변경 (백엔드C)")
@RestController
@RequestMapping("/api/admin/group-buys")
@RequiredArgsConstructor
public class AdminShippingController {

    private final GroupBuyStatusService groupBuyStatusService;

    @Operation(summary = "배송 단계 변경",
            description = "목표 달성(SUCCESS)한 공동구매만 NONE → READY → SHIPPING → DELIVERED 순서로 한 단계씩 바꿉니다.<br>"
                    + "DELIVERED가 되면 delivered_at이 기록되고, 구매자는 [구매 확정]을 누를 수 있습니다. "
                    + "누르지 않으면 7일 뒤 자동으로 구매 확정됩니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "변경 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 입력값 오류 (shippingStatus 없음·잘못된 값)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 / AUTH_003 / AUTH_005",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자 아님",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "GROUP_BUY_001 공동구매 없음",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
                    description = "ORDER_007 배송 단계를 바꿀 수 없음 (목표 달성 전·단계 건너뛰기·되돌리기)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PatchMapping("/{groupBuyId}/shipping-status")
    public ApiResponse<ShippingStatusResponse> changeShippingStatus(
            @PathVariable Long groupBuyId, @Valid @RequestBody ShippingStatusUpdateRequest request) {
        return ApiResponse.success(groupBuyStatusService.changeShippingStatus(groupBuyId, request.shippingStatus()));
    }
}
