package com.shop.domain.payment.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 토스 에러 응답 본문 { "code": "...", "message": "..." } */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TossErrorResponse(String code, String message) {
}
