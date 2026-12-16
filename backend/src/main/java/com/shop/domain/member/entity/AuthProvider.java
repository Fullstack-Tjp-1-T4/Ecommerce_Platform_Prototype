package com.shop.domain.member.entity;

/** 가입 방법. LOCAL은 이메일·비밀번호 가입, 나머지는 소셜 로그인 */
public enum AuthProvider {
    LOCAL,
    KAKAO,
    GOOGLE
}
