package com.shop.domain.order.controller;

import com.shop.domain.order.dto.OrderCancelRequest;
import com.shop.domain.order.dto.OrderCreateRequest;
import com.shop.domain.order.dto.OrderCreateResponse;
import com.shop.domain.order.dto.OrderDetailResponse;
import com.shop.domain.order.dto.OrderSummaryResponse;
import com.shop.domain.order.entity.OrderStatus;
import com.shop.domain.order.service.OrderService;
import com.shop.global.response.ApiResponse;
import com.shop.global.response.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 모든 API가 로그인 필요: 토큰 오류는 401 AUTH_002(만료) / AUTH_003(유효하지 않음) / AUTH_005(토큰 없음) */
@Tag(name = "Order", description = "주문·공동구매 참여·참여 취소·구매 확정 (백엔드C)")
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @Operation(summary = "주문 생성 (공동구매 참여 신청)",
            description = "장바구니 또는 상세 페이지에서 주문합니다. 공동구매마다 수량을 보내고, 배송지는 주문할 때 입력합니다.<br>"
                    + "서버가 모집 중·마감 전·남은 수량을 확인하고 금액(단가 × 수량 + 1인당 배송비)을 계산해 "
                    + "<b>결제 대기(PENDING)</b> 주문을 만듭니다. 수량은 결제 승인 때 차감됩니다.<br>"
                    + "<b>프론트:</b> 응답의 orderNumber → 토스 결제창 orderId, orderName → orderName, "
                    + "totalPrice → amount로 넘겨 결제창을 엽니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "주문 생성 (PENDING)"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 입력값 오류 (수량 1 미만, 전화번호 형식, 같은 공동구매 중복 등) / GROUP_BUY_004 참여할 수 없는 공동구매 (모집 중 아님·기간 아님)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 / AUTH_003 / AUTH_005",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "GROUP_BUY_001 공동구매 없음 / MEMBER_002 회원 없음",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
                    description = "ORDER_002 남은 수량 부족 / GROUP_BUY_007 1인당 최대 구매 수량 초과 (이미 결제한 수량 포함)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping
    public ResponseEntity<ApiResponse<OrderCreateResponse>> createOrder(@AuthenticationPrincipal Long memberId,
                                                                        @Valid @RequestBody OrderCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(orderService.createOrder(memberId, request)));
    }

    @Operation(summary = "내 주문 목록",
            description = "최근 주문 순입니다. page는 0부터 시작합니다 (size 기본 10, 최대 100: 100보다 크면 100으로 맞춥니다).\n\n"
                    + "status로 주문 상태를 거를 수 있습니다 (여러 개 가능: ?status=PAID&status=CONFIRMED 또는 "
                    + "?status=PAID,CONFIRMED). 안 넣으면 모든 상태의 주문이 나옵니다. 페이지·totalElements는 거른 결과 기준이고, "
                    + "없는 상태 값이면 400 COMMON_001입니다. 주문 단위로 거르므로 items에는 그 주문의 상품 줄이 모두 나옵니다.\n\n"
                    + "주문마다 items에 주문 상품 목록이 들어 있습니다 (공동구매 참여 인원·목표 인원·마감 시각, "
                    + "혼자 살 때 배송비, 배송비 절감액 savingAmount 포함). 마이페이지 참여 내역은 "
                    + "결제 완료(PAID)·구매 확정(CONFIRMED) 주문의 items를 펼쳐 쓰면 됩니다. "
                    + "savingAmount는 모집 중이면 예상값입니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 status에 없는 주문 상태 값",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 / AUTH_003 / AUTH_005",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @GetMapping("/me")
    public ApiResponse<PageResponse<OrderSummaryResponse>> getMyOrders(
            @AuthenticationPrincipal Long memberId,
            @Parameter(description = "주문 상태로 거르기 (선택, 여러 개 가능). 안 넣으면 전체")
            @RequestParam(name = "status", required = false) List<OrderStatus> statuses,
            @ParameterObject @PageableDefault(size = 10, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return ApiResponse.success(orderService.getMyOrders(memberId, statuses, pageable));
    }

    @Operation(summary = "주문 상세",
            description = "주문 상품·배송 단계·결제 정보를 함께 돌려줍니다. cancelable·confirmable로 버튼 표시 여부를 정하면 됩니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 / AUTH_003 / AUTH_005",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "ORDER_004 본인 주문 아님",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "ORDER_001 주문 없음",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @GetMapping("/{orderId}")
    public ApiResponse<OrderDetailResponse> getOrder(@AuthenticationPrincipal Long memberId,
                                                     @PathVariable Long orderId) {
        return ApiResponse.success(orderService.getOrder(memberId, orderId));
    }

    @Operation(summary = "참여 취소·환불",
            description = "결제 대기(PENDING) 주문은 언제든 취소합니다.<br>"
                    + "결제 완료(PAID) 주문은 <b>공동구매 마감 전까지만</b> 취소할 수 있고, 판매 수량·참여 인원을 되돌린 뒤 "
                    + "토스로 남은 금액을 전부 환불합니다. 토스 환불이 실패하면 아무것도 바뀌지 않습니다(PAYMENT_004).<br>"
                    + "본문은 생략할 수 있습니다. reason을 보내면 토스 환불 사유로 씁니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "취소 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 입력값 오류 (사유 200자 초과)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 / AUTH_003 / AUTH_005",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "ORDER_004 본인 주문 아님",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "ORDER_001 주문 없음",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
                    description = "ORDER_005 취소할 수 없는 상태 (마감 지남·이미 취소·구매 확정 등)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502",
                    description = "PAYMENT_004 토스 환불 실패",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping("/{orderId}/cancel")
    public ApiResponse<OrderDetailResponse> cancelOrder(@AuthenticationPrincipal Long memberId,
                                                        @PathVariable Long orderId,
                                                        @Valid @RequestBody(required = false) OrderCancelRequest request) {
        String reason = request == null ? null : request.reason();
        return ApiResponse.success(orderService.cancelOrder(memberId, orderId, reason));
    }

    @Operation(summary = "구매 확정",
            description = "배송 완료(DELIVERED) 후 구매자가 누릅니다. 누르지 않으면 배송 완료 7일 뒤 자동으로 확정됩니다.<br>"
                    + "구매 확정된 주문 상품만 리뷰를 쓸 수 있습니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "구매 확정 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "AUTH_002 / AUTH_003 / AUTH_005",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "ORDER_004 본인 주문 아님",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "ORDER_001 주문 없음",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
                    description = "ORDER_006 구매 확정할 수 없는 상태 (배송 완료 전 · 이미 확정)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping("/{orderId}/confirm")
    public ApiResponse<OrderDetailResponse> confirmPurchase(@AuthenticationPrincipal Long memberId,
                                                            @PathVariable Long orderId) {
        return ApiResponse.success(orderService.confirmPurchase(memberId, orderId));
    }
}
