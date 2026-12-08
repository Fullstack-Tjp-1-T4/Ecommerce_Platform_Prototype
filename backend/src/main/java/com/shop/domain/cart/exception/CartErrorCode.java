package com.shop.domain.cart.exception;

import com.shop.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** 장바구니(CART) 에러 코드 */
@Getter
@RequiredArgsConstructor
public enum CartErrorCode implements ErrorCode {

    CART_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "CART_001", "장바구니 항목을 찾을 수 없습니다."),
    NOT_CART_ITEM_OWNER(HttpStatus.FORBIDDEN, "CART_002", "본인의 장바구니 항목만 변경할 수 있습니다."),
    QUANTITY_EXCEEDED(HttpStatus.BAD_REQUEST, "CART_003", "남은 수량을 초과했습니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
