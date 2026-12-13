package com.shop.domain.external.exception;

import com.shop.global.exception.CustomException;
import lombok.Getter;

/** 이미 가져온 외부 상품 (EXTERNAL_005, 409). 응답 data에 기존 productId를 담는다 */
@Getter
public class ExternalProductAlreadyImportedException extends CustomException {

    private final Long productId;

    public ExternalProductAlreadyImportedException(Long productId) {
        super(ExternalProductErrorCode.ALREADY_IMPORTED);
        this.productId = productId;
    }
}
