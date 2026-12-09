package com.shop.domain.groupbuy.exception;

import com.shop.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** 공동구매(GROUP_BUY) 에러 코드 (통합 설계서 8장. GROUP_BUY_005는 팀장님 승인 후 8장에 추가) */
@Getter
@RequiredArgsConstructor
public enum GroupBuyErrorCode implements ErrorCode {

    GROUP_BUY_NOT_FOUND(HttpStatus.NOT_FOUND, "GROUP_BUY_001", "공동구매를 찾을 수 없습니다."),
    INVALID_PERIOD(HttpStatus.BAD_REQUEST, "GROUP_BUY_002", "공동구매 기간이 올바르지 않습니다."),
    INVALID_MAX_COUNT(HttpStatus.BAD_REQUEST, "GROUP_BUY_003", "목표 인원은 한정 수량보다 클 수 없습니다."),
    NOT_PURCHASABLE(HttpStatus.BAD_REQUEST, "GROUP_BUY_004", "참여할 수 없는 공동구매입니다."),
    ALREADY_OPEN(HttpStatus.CONFLICT, "GROUP_BUY_005", "이미 모집 중인 공동구매가 있습니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
