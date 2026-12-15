package com.shop.domain.groupbuy.controller;

import com.shop.domain.groupbuy.dto.GroupBuyCreateRequest;
import com.shop.domain.groupbuy.dto.GroupBuySuggestionResponse;
import com.shop.domain.groupbuy.service.GroupBuyService;
import com.shop.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Admin - GroupBuy", description = "관리자 공동구매 관리")
@RestController
@RequestMapping("/api/admin/group-buys")
@RequiredArgsConstructor
public class AdminGroupBuyController {

    private final GroupBuyService groupBuyService;

    @Operation(summary = "공동구매 등록",
            description = "응답 data는 생성된 groupBuyId입니다.<br>"
                    + "같은 상품에 모집 중(OPEN)인 공동구매가 있으면 등록할 수 없습니다. "
                    + "이전 공동구매가 SUCCESS·FAILED로 끝났으면 다시 등록할 수 있습니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "등록 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 입력값 오류 / GROUP_BUY_002 기간 오류 / GROUP_BUY_003 목표 인원 > 한정 수량 / "
                            + "GROUP_BUY_006 1인당 최대 구매 수량이 floor(한정 수량 / 목표 인원) 초과 / "
                            + "GROUP_BUY_008 구간 배송비 순서 오류 (10명 미만 ≥ 10~19명 ≥ 20명 이상이어야 함)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자만 가능",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "PRODUCT_001 상품 없음",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
                    description = "GROUP_BUY_005 이미 모집 중인 공동구매가 있음 (마감 시각이 지나도 아직 닫히기 전이면 포함)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping
    public ResponseEntity<ApiResponse<Long>> createGroupBuy(@Valid @RequestBody GroupBuyCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(groupBuyService.createGroupBuy(request)));
    }

    @Operation(summary = "공동구매 등록 추천값",
            description = "구간(목표 인원 10·20·30명)을 고르면 상품 형식(LP·CD·카세트·그 외)·장수·한정·박스세트로 "
                    + "가격·배송비·인원·수량·기간을 계산해 돌려줍니다. 등록 화면을 미리 채우는 용도이고, "
                    + "그대로 또는 고쳐서 공동구매 등록 API로 보내면 됩니다.<br>"
                    + "배송비는 #41 인원 구간 방식입니다: shippingFeeTier1(10명 미만) = 10명 총액÷10, "
                    + "shippingFeeTier2(10~19명) = 10명 총액÷10, shippingFeeTier3(20명 이상) = 20명 총액÷20. "
                    + "인원이 늘어 구간이 내려가면 목표 달성 마감 때 더 낸 배송비를 차액 환불합니다. "
                    + "형식 정보가 없는 상품(직접 등록 등)은 그 외 형식 1장으로 계산합니다. 저장은 하지 않습니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 구간이 10·20·30이 아님",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "AUTH_004 관리자만 가능",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "PRODUCT_001 상품 없음",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @GetMapping("/suggestion")
    public ResponseEntity<ApiResponse<GroupBuySuggestionResponse>> suggest(
            @Parameter(description = "상품 ID", example = "12") @RequestParam Long productId,
            @Parameter(description = "구간 = 목표 인원 (10, 20, 30)", example = "10")
            @RequestParam(defaultValue = "10") int tier) {
        return ResponseEntity.ok(ApiResponse.success(groupBuyService.suggest(productId, tier)));
    }
}
