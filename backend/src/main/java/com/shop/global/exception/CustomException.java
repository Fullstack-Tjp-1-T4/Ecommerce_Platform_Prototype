package com.shop.global.exception;

import lombok.Getter;

/**
 * 비즈니스 예외. 서비스에서 {@code throw new CustomException(MemberErrorCode.MEMBER_NOT_FOUND);} 처럼 던지면
 * GlobalExceptionHandler가 ApiResponse 실패 응답으로 바꿔 준다.
 */
@Getter
public class CustomException extends RuntimeException {

    private final ErrorCode errorCode;

    public CustomException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    /** 기본 메시지 대신 상세 메시지를 내려 줄 때 */
    public CustomException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
