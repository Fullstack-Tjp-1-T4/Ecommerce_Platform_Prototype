package com.shop.domain.member.oauth;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 카카오 사용자 정보(/v2/user/me) 응답 중 쓰는 값. id = 카카오 회원번호 (앱마다 고유).
 * 이메일·닉네임은 카카오 콘솔의 동의항목 설정과 회원의 동의에 따라 없을 수 있다.
 */
public record KakaoUserInfo(Long id, @JsonProperty("kakao_account") Account account) {

    /** 카카오가 유효·인증을 확인한 이메일만 준다. 아니면 null */
    public String verifiedEmail() {
        if (account == null || account.email() == null || account.email().isBlank()
                || !Boolean.TRUE.equals(account.emailValid()) || !Boolean.TRUE.equals(account.emailVerified())) {
            return null;
        }
        return account.email().strip();
    }

    /** 카카오 닉네임. 동의하지 않았으면 null */
    public String nickname() {
        return account == null || account.profile() == null ? null : account.profile().nickname();
    }

    public record Account(
            String email,
            @JsonProperty("is_email_valid") Boolean emailValid,
            @JsonProperty("is_email_verified") Boolean emailVerified,
            Profile profile) {
    }

    public record Profile(String nickname) {
    }
}
