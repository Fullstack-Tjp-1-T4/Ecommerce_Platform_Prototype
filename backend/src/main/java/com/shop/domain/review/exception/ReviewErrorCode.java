package com.shop.domain.review.exception;

import com.shop.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** 리뷰(REVIEW) 에러 코드 */
@Getter
@RequiredArgsConstructor
public enum ReviewErrorCode implements ErrorCode {

    REVIEW_NOT_FOUND(HttpStatus.NOT_FOUND, "REVIEW_001", "리뷰를 찾을 수 없습니다."),
    DUPLICATE_REVIEW(HttpStatus.CONFLICT, "REVIEW_002", "이미 리뷰를 작성한 주문 상품입니다."),
    NOT_PURCHASE_CONFIRMED(HttpStatus.BAD_REQUEST, "REVIEW_003", "구매 확정된 주문만 리뷰를 작성할 수 있습니다."),
    NOT_REVIEW_WRITER(HttpStatus.FORBIDDEN, "REVIEW_004", "본인의 리뷰만 수정·삭제할 수 있습니다."),
    REVIEW_IMAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "REVIEW_005", "리뷰 사진을 찾을 수 없습니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
