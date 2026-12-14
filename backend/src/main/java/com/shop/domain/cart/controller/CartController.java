package com.shop.domain.cart.controller;

import com.shop.domain.cart.dto.CartItemAddRequest;
import com.shop.domain.cart.dto.CartItemUpdateRequest;
import com.shop.domain.cart.dto.CartResponse;
import com.shop.domain.cart.service.CartService;
import com.shop.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Cart", description = "장바구니 (로그인 필요)")
@RestController
@RequestMapping("/api/cart-items")
@RequiredArgsConstructor
public class CartController {

    private final CartService cartService;

    @Operation(summary = "장바구니 담기", description = "이미 담긴 공동구매면 수량이 더해집니다. 응답 data는 cartItemId입니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "담기 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
                    description = "COMMON_001 입력값 오류 / GROUP_BUY_004 참여할 수 없는 공동구매 (모집 중이 아니거나 기간 밖. "
                            + "통합 설계서 8장에 없는 추가 코드) / CART_003 남은 수량 초과",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "GROUP_BUY_001 공동구매 없음",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
                    description = "GROUP_BUY_007 1인당 최대 구매 수량 초과 (이미 결제한 수량 + 장바구니 수량, 수량 변경도 같음)",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping
    public ResponseEntity<ApiResponse<Long>> addCartItem(@AuthenticationPrincipal Long memberId,
                                                         @Valid @RequestBody CartItemAddRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(cartService.addCartItem(memberId, request)));
    }

    @Operation(summary = "내 장바구니 조회")
    @GetMapping
    public ApiResponse<CartResponse> getCart(@AuthenticationPrincipal Long memberId) {
        return ApiResponse.success(cartService.getCart(memberId));
    }

    @Operation(summary = "장바구니 수량 변경")
    @PatchMapping("/{cartItemId}")
    public ApiResponse<Void> updateCartItem(@AuthenticationPrincipal Long memberId,
                                            @PathVariable Long cartItemId,
                                            @Valid @RequestBody CartItemUpdateRequest request) {
        cartService.updateCartItem(memberId, cartItemId, request);
        return ApiResponse.success();
    }

    @Operation(summary = "장바구니 항목 삭제")
    @DeleteMapping("/{cartItemId}")
    public ApiResponse<Void> deleteCartItem(@AuthenticationPrincipal Long memberId,
                                            @PathVariable Long cartItemId) {
        cartService.deleteCartItem(memberId, cartItemId);
        return ApiResponse.success();
    }
}
