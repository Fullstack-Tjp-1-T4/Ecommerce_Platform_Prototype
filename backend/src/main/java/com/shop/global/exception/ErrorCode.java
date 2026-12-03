package com.shop.global.exception;

import org.springframework.http.HttpStatus;

/**
 * 에러 코드 인터페이스.
 * 각 도메인은 자기 패키지에 enum을 만들어 이 인터페이스를 구현한다.
 * (예: domain/product/exception/ProductErrorCode) → 한 파일을 여러 명이 고치지 않아 merge 충돌이 줄어든다.
 */
public interface ErrorCode {

    HttpStatus getStatus();

    String getCode();

    String getMessage();
}
