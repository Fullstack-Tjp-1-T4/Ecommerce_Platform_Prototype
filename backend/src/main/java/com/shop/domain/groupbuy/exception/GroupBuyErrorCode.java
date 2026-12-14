package com.shop.domain.groupbuy.exception;

import com.shop.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * 공동구매(GROUP_BUY) 에러 코드 (통합 설계서 8장. GROUP_BUY_005는 팀장님 승인 후 8장에 추가,
 * GROUP_BUY_006·007은 1인당 구매 수량 제한으로 추가 · 팀장님 확인 12/11, GROUP_BUY_008은 인원 구간별 배송비로 추가)
 */
@Getter
@RequiredArgsConstructor
public enum GroupBuyErrorCode implements ErrorCode {

    GROUP_BUY_NOT_FOUND(HttpStatus.NOT_FOUND, "GROUP_BUY_001", "공동구매를 찾을 수 없습니다."),
    INVALID_PERIOD(HttpStatus.BAD_REQUEST, "GROUP_BUY_002", "공동구매 기간이 올바르지 않습니다."),
    INVALID_MAX_COUNT(HttpStatus.BAD_REQUEST, "GROUP_BUY_003", "목표 인원은 한정 수량보다 클 수 없습니다."),
    NOT_PURCHASABLE(HttpStatus.BAD_REQUEST, "GROUP_BUY_004", "참여할 수 없는 공동구매입니다."),
    ALREADY_OPEN(HttpStatus.CONFLICT, "GROUP_BUY_005", "이미 모집 중인 공동구매가 있습니다."),
    INVALID_MAX_PER_MEMBER(HttpStatus.BAD_REQUEST, "GROUP_BUY_006",
            "1인당 구매 수량은 1 이상, 한정 수량 ÷ 목표 인원(내림) 이하로 정해야 합니다."),
    PER_MEMBER_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "GROUP_BUY_007", "1인당 구매 가능 수량을 넘었습니다."),
    INVALID_SHIPPING_FEE_TIERS(HttpStatus.BAD_REQUEST, "GROUP_BUY_008",
            "구간 배송비는 인원이 많은 구간일수록 같거나 낮아야 합니다. (10명 미만 ≥ 10~19명 ≥ 20명 이상)");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
