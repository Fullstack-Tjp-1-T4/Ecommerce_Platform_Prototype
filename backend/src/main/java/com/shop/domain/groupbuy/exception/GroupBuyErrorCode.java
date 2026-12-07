package com.shop.domain.groupbuy.exception;

import com.shop.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** 공동구매(GROUPBUY) 에러 코드 */
@Getter
@RequiredArgsConstructor
public enum GroupBuyErrorCode implements ErrorCode {

    GROUP_BUY_NOT_FOUND(HttpStatus.NOT_FOUND, "GROUPBUY_001", "공동구매를 찾을 수 없습니다."),
    INVALID_PERIOD(HttpStatus.BAD_REQUEST, "GROUPBUY_002", "공동구매 기간이 올바르지 않습니다."),
    NOT_PURCHASABLE(HttpStatus.BAD_REQUEST, "GROUPBUY_003", "참여할 수 없는 공동구매입니다."),
    INVALID_MAX_QUANTITY(HttpStatus.BAD_REQUEST, "GROUPBUY_004", "한정 수량은 목표 인원 이상이어야 합니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
