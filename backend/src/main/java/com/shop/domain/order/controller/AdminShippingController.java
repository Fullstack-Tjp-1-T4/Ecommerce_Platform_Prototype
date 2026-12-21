package com.shop.domain.order.controller;

import com.shop.domain.order.dto.ShipmentListResponse;
import com.shop.domain.order.dto.ShipmentResponse;
import com.shop.domain.order.dto.ShippingStatusResponse;
import com.shop.domain.order.dto.ShippingStatusUpdateRequest;
import com.shop.domain.order.dto.TrackingRegisterRequest;
import com.shop.domain.order.dto.TrackingRegisterResponse;
import com.shop.domain.order.service.GroupBuyStatusService;
import com.shop.domain.order.service.TrackingService;
import com.shop.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 배송 단계 변경 (12장 C31 제안)·국내 배송 운송장 등록 (2차). /api/admin/** 는 ADMIN만 호출할 수 있다. */
@Tag(name = "Admin - Shipping", description = "관리자 공동구매 배송 단계 변경·운송장 등록 (백엔드C)")
@RestController
@RequestMapping("/api/admin/group-buys")
@RequiredArgsConstructor
public class AdminShippingController {

    private final GroupBuyStatusService groupBuyStatusService;
    private final TrackingService trackingService;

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

    @Operation(summary = "배송 대상 목록 (운송장 입력 화면)",
            description = "공동구매의 배송 대상(결제 완료·구매 확정 주문의 취소되지 않은 상품)을 주문 상품 id 순으로 돌려줍니다.<br>"
                    + "수령인 이름·연락처·주소와 지금 등록된 운송장이 들어 있습니다 (관리자 전용).<br>"
                    + "page는 0부터, size는 1~1000 (기본 100). missingTrackingCount는 운송장을 아직 넣지 않은 수(전체 기준)입니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 page·size 범위 오류",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 / AUTH_003 / AUTH_005",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자 아님",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "GROUP_BUY_001 공동구매 없음",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @GetMapping("/{groupBuyId}/shipments")
    public ApiResponse<ShipmentListResponse> getShipments(
            @PathVariable Long groupBuyId,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "page는 0 이상이어야 합니다.") int page,
            @RequestParam(defaultValue = "100") @Min(value = 1, message = "size는 1 이상이어야 합니다.")
            @Max(value = TrackingService.MAX_PAGE_SIZE, message = "size는 1000 이하여야 합니다.") int size) {
        return ApiResponse.success(trackingService.getShipments(groupBuyId, page, size));
    }

    @Operation(summary = "운송장 일괄 등록·수정",
            description = "주문 상품별 택배사·운송장 번호를 한 번에 등록합니다 (최대 1000줄). 이미 있으면 덮어쓰고, 보내지 않은 줄은 그대로입니다.<br>"
                    + "등록 조건: 공동구매가 목표 달성(SUCCESS)이고 배송 단계가 READY·SHIPPING·DELIVERED, "
                    + "주문이 결제 완료·구매 확정이고 주문 상품이 취소되지 않음.<br>"
                    + "운송장 번호는 숫자 9~14자리이며 하이픈·공백은 지우고 저장합니다. 같은 번호를 여러 줄에 넣을 수 있습니다(합포장).<br>"
                    + "<b>한 줄이라도 틀리면 아무것도 저장하지 않습니다.</b> 오류 메시지에 몇 번째 줄인지(items[i]) 나옵니다.<br>"
                    + "<b>배송 단계는 바꾸지 않습니다.</b> missingTrackingCount가 0이 되면 배송 단계 변경 API로 SHIPPING으로 바꿔 주세요.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "등록 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 입력값 오류 (빈 목록·1000줄 초과·orderItemId 중복·택배사 없음·잘못된 값·"
                            + "운송장 번호 형식, message에 \"items[i].필드: 이유\")",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 / AUTH_003 / AUTH_005",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자 아님",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "GROUP_BUY_001 공동구매 없음 / ORDER_012 주문 상품 없음(없는 id이거나 다른 공동구매의 주문 상품)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
                    description = "ORDER_011 운송장을 등록할 수 없는 상태 (목표 달성 전·배송 준비 전·취소된 상품·결제 전 주문 등)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PutMapping("/{groupBuyId}/trackings")
    public ApiResponse<TrackingRegisterResponse> registerTrackings(
            @PathVariable Long groupBuyId, @Valid @RequestBody TrackingRegisterRequest request) {
        return ApiResponse.success(trackingService.registerTrackings(groupBuyId, request.items()));
    }

    @Operation(summary = "운송장 삭제",
            description = "잘못 넣은 운송장을 지웁니다 (택배사·번호가 null이 됨). 이미 없으면 그대로 200입니다.<br>"
                    + "고치기만 하려면 일괄 등록 API에 그 줄만 다시 보내면 됩니다. 응답 data는 지운 뒤의 그 줄입니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "삭제 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 / AUTH_003 / AUTH_005",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자 아님",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "GROUP_BUY_001 공동구매 없음 / ORDER_012 주문 상품 없음(없는 id이거나 다른 공동구매의 주문 상품)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
                    description = "ORDER_011 운송장을 지울 수 없는 상태",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @DeleteMapping("/{groupBuyId}/order-items/{orderItemId}/tracking")
    public ApiResponse<ShipmentResponse> deleteTracking(@PathVariable Long groupBuyId, @PathVariable Long orderItemId) {
        return ApiResponse.success(trackingService.deleteTracking(groupBuyId, orderItemId));
    }
}
