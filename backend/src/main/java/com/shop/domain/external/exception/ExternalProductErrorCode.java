package com.shop.domain.external.exception;

import com.shop.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/** 외부 상품 API(Discogs 등) 연동 에러 코드 */
@Getter
@RequiredArgsConstructor
public enum ExternalProductErrorCode implements ErrorCode {

    NOT_FOUND(HttpStatus.NOT_FOUND, "EXTERNAL_001",
            "외부 상품을 찾을 수 없거나 미리보기 대상이 아닙니다. (실물 형식·이미지가 있는 상품만)"),
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "EXTERNAL_002",
            "외부 상품 서비스 요청 한도를 넘었습니다. 1분 뒤 다시 시도해 주세요."),
    UPSTREAM_ERROR(HttpStatus.BAD_GATEWAY, "EXTERNAL_003",
            "외부 상품 서비스와 통신하지 못했습니다. 잠시 후 다시 시도해 주세요."),
    NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "EXTERNAL_004",
            "외부 상품 서비스 설정 오류로 조회할 수 없습니다. 관리자에게 문의해 주세요."),
    ALREADY_IMPORTED(HttpStatus.CONFLICT, "EXTERNAL_005", "이미 가져온 외부 상품입니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
