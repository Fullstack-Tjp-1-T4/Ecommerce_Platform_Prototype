package com.shop.domain.member.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** 비밀번호 변경. 현재 비밀번호가 맞아야 바꿀 수 있다. */
public record PasswordChangeRequest(
        @Schema(example = "password123")
        @NotBlank(message = "현재 비밀번호를 입력해 주세요.")
        String currentPassword,

        @Schema(example = "newPassword123", description = "영문·숫자 포함 8~20자")
        @NotNull(message = "새 비밀번호를 입력해 주세요.")
        @Pattern(regexp = MemberPatterns.PASSWORD, message = MemberPatterns.PASSWORD_MESSAGE)
        String newPassword
) {
}
