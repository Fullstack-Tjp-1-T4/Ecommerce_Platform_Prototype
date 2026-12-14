package com.shop.domain.external.exception;

import com.shop.global.exception.CustomException;

/**
 * 외부 API가 실제로 HTTP 404를 돌려준 경우 (외부에서 상품이 없어짐). 코드는 EXTERNAL_001과 같다.
 * 미리보기 조건(실물 형식·이미지)에 안 맞아 빠진 경우는 이 예외가 아니라 일반 CustomException(EXTERNAL_001)이다.
 * 갱신 스케줄러가 "없어진 상품"과 "미리보기 대상이 아닌 상품"을 구분할 때 쓴다.
 */
public class ExternalProductGoneException extends CustomException {

    public ExternalProductGoneException() {
        super(ExternalProductErrorCode.NOT_FOUND);
    }
}
