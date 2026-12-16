package com.shop.domain.member.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 회원 탈퇴. 일반 회원은 현재 비밀번호가 맞아야 탈퇴할 수 있다 (소셜 로그인 회원은 비밀번호 없이 탈퇴, 본문 생략 가능). */
public record WithdrawRequest(
        @Schema(example = "password123", description = "현재 비밀번호 (일반 회원 필수, 소셜 로그인 회원은 생략)")
        String password
) {
}
