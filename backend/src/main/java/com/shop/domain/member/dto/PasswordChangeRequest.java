package com.shop.domain.member.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 비밀번호 변경. 현재 비밀번호가 맞아야 바꿀 수 있다. */
public record PasswordChangeRequest(
        @Schema(example = "password123")
        @NotBlank(message = "현재 비밀번호를 입력해 주세요.")
        String currentPassword,

        @Schema(example = "newPassword123")
        @NotBlank(message = "새 비밀번호를 입력해 주세요.")
        @Size(min = 8, max = 20, message = "비밀번호는 8~20자로 입력해 주세요.")
        String newPassword
) {
}
