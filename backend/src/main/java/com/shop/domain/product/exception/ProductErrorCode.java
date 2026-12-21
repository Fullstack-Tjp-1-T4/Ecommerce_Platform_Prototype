package com.shop.domain.product.exception;

import com.shop.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** 상품(PRODUCT) 에러 코드 */
@Getter
@RequiredArgsConstructor
public enum ProductErrorCode implements ErrorCode {

    PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "PRODUCT_001", "상품을 찾을 수 없습니다."),
    UNSUPPORTED_IMAGE_TYPE(HttpStatus.BAD_REQUEST, "PRODUCT_002", "지원하지 않는 이미지 형식입니다."),
    IMAGE_SIZE_EXCEEDED(HttpStatus.BAD_REQUEST, "PRODUCT_003", "이미지 크기가 너무 큽니다. (최대 5MB)"),
    /** 없는 이미지 id이거나, 다른 상품의 이미지 id (상품을 넘나들어 지우지 못하게 같은 404로 답한다) */
    PRODUCT_IMAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "PRODUCT_004", "상품 이미지를 찾을 수 없습니다."),
    /** 사진 순서 변경: 같은 imageId가 두 번 이상 들어 있음 */
    PRODUCT_IMAGE_ORDER_DUPLICATED(HttpStatus.BAD_REQUEST, "PRODUCT_005", "같은 사진이 두 번 들어 있습니다."),
    /** 사진 순서 변경: 이 상품의 사진 중 빠진 것이 있음 (화면이 오래됨: 그 사이 다른 관리자가 사진을 올렸을 수 있다) */
    PRODUCT_IMAGE_ORDER_MISMATCH(HttpStatus.CONFLICT, "PRODUCT_006",
            "사진 목록이 바뀌었습니다. 새로 고친 뒤 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
