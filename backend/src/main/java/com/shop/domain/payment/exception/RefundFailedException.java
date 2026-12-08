package com.shop.domain.payment.exception;

import com.shop.global.exception.CustomException;
import lombok.Getter;

/**
 * 토스 환불(결제 취소) 실패. 응답은 PAYMENT_004(502).
 * 환불하려던 트랜잭션은 이 예외로 전체 롤백되고, 호출한 쪽이 트랜잭션이 끝난 뒤
 * PaymentService.recordRefundFailure로 실패 기록(payment_log FAIL)을 남긴다.
 */
@Getter
public class RefundFailedException extends CustomException {

    private final Long orderId;

    /** 토스 에러 코드 (응답을 받지 못했으면 NETWORK_ERROR) */
    private final String tossCode;

    /** payment_log에 남길 내용 */
    private final String detail;

    public RefundFailedException(Long orderId, String tossCode, String detail, String tossMessage) {
        super(PaymentErrorCode.CANCEL_FAILED, PaymentErrorCode.CANCEL_FAILED.getMessage() + " (" + tossMessage + ")");
        this.orderId = orderId;
        this.tossCode = tossCode;
        this.detail = detail;
    }
}
