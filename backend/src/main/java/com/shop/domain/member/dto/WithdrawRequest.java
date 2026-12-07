package com.shop.domain.member.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** 회원 탈퇴. 현재 비밀번호가 맞아야 탈퇴할 수 있다. */
public record WithdrawRequest(
        @Schema(example = "password123", description = "현재 비밀번호")
        @NotBlank(message = "비밀번호를 입력해 주세요.")
        String password
) {
}
