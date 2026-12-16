package com.shop.domain.member.oauth;

import com.fasterxml.jackson.annotation.JsonProperty;

/** 구글 userinfo 응답 중 쓰는 값. sub = 구글 계정 고유 ID */
public record GoogleUserInfo(
        String sub,
        String email,
        @JsonProperty("email_verified") Boolean emailVerified,
        String name) {
}
