package com.shop.domain.payment.client;

import lombok.Getter;

/** 토스페이먼츠 API 호출 실패 */
@Getter
public class TossPaymentsException extends RuntimeException {

    /** 토스 응답 HTTP 상태 (응답을 받지 못했으면 0) */
    private final int httpStatus;

    /** 토스 에러 코드 (예: REJECT_CARD_PAYMENT). 통신 실패는 NETWORK_ERROR */
    private final String code;

    /**
     * 토스가 요청을 처리했는지 알 수 없는 경우 (통신 실패·타임아웃·토스 서버 5xx).
     * 결제 승인이라면 실제로는 승인됐을 수도 있으므로, 취소 API로 정리해야 한다.
     */
    private final boolean unknownResult;

    public TossPaymentsException(int httpStatus, String code, String message, boolean unknownResult) {
        super(message);
        this.httpStatus = httpStatus;
        this.code = code;
        this.unknownResult = unknownResult;
    }
}
