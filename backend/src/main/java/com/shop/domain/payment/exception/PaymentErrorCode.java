package com.shop.domain.payment.exception;

import com.shop.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** 결제(PAYMENT) 에러 코드 (설계서 8장) */
@Getter
@RequiredArgsConstructor
public enum PaymentErrorCode implements ErrorCode {

    AMOUNT_MISMATCH(HttpStatus.BAD_REQUEST, "PAYMENT_001", "결제 금액이 주문 금액과 다릅니다."),
    ALREADY_PROCESSED(HttpStatus.CONFLICT, "PAYMENT_002", "이미 처리된 결제입니다."),
    APPROVAL_FAILED(HttpStatus.BAD_GATEWAY, "PAYMENT_003", "결제 승인에 실패했습니다."),
    CANCEL_FAILED(HttpStatus.BAD_GATEWAY, "PAYMENT_004", "결제 취소(환불)에 실패했습니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
