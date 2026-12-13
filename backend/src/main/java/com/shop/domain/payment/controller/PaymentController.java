package com.shop.domain.payment.controller;

import com.shop.domain.payment.dto.PaymentConfirmRequest;
import com.shop.domain.payment.dto.PaymentConfirmResponse;
import com.shop.domain.payment.service.PaymentService;
import com.shop.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Payment", description = "토스페이먼츠 결제 승인 (백엔드C)")
@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    @Operation(summary = "결제 승인 (금액 검증)",
            description = "토스 결제창이 successUrl로 돌아오면, 주소의 paymentKey·orderId·amount를 그대로 보내 승인합니다.<br>"
                    + "서버가 주문 금액과 비교하고(다르면 토스를 부르지 않고 PAYMENT_001), "
                    + "판매 수량·참여 인원 증가 → 토스 승인 → PAID → 장바구니 비움을 한 트랜잭션으로 처리합니다.<br>"
                    + "실패하면 모두 롤백되고 주문은 FAILED가 됩니다. 다시 결제하려면 주문을 새로 만듭니다.<br>"
                    + "같은 요청을 다시 보내면(새로고침) 처음 승인 결과를 그대로 돌려줍니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "승인 성공 (PAID)"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "PAYMENT_001 결제 금액 불일치 / COMMON_001 입력값 오류 / GROUP_BUY_004 참여할 수 없는 공동구매 (모집 중 아님·기간 아님)",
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
                    description = "PAYMENT_002 이미 처리된 결제 / ORDER_002 남은 수량 부족 / "
                            + "GROUP_BUY_007 1인당 최대 구매 수량 초과 / "
                            + "ORDER_009 참여 인원이 줄어 인원 구간 배송비가 주문 때보다 올라감 (새로 주문 필요)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502",
                    description = "PAYMENT_003 토스 결제 승인 실패 (메시지에 토스 사유 포함)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping("/confirm")
    public ApiResponse<PaymentConfirmResponse> confirm(@AuthenticationPrincipal Long memberId,
                                                       @Valid @RequestBody PaymentConfirmRequest request) {
        return ApiResponse.success(paymentService.confirm(memberId, request));
    }
}
