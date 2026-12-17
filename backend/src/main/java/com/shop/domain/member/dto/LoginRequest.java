package com.shop.domain.member.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @Schema(example = "user@example.com")
        @NotBlank(message = "이메일을 입력해 주세요.")
        String email,

        @Schema(example = "password123")
        @NotBlank(message = "비밀번호를 입력해 주세요.")
        String password,

        @Schema(description = "로그인 상태 유지. true면 Refresh Token 7일, 없거나 false면 30분 (재발급해도 처음 선택이 이어짐)",
                example = "false")
        boolean rememberMe
) {
    /** 로그인 상태 유지 안 함 */
    public LoginRequest(String email, String password) {
        this(email, password, false);
    }
}
