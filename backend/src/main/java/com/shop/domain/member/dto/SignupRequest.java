package com.shop.domain.member.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SignupRequest(
        @Schema(example = "user@example.com")
        @NotBlank(message = "이메일을 입력해 주세요.")
        @Email(message = "이메일 형식이 올바르지 않습니다.")
        @Size(max = 100, message = "이메일은 100자 이하로 입력해 주세요.")
        String email,

        @Schema(example = "password123", description = "영문·숫자 포함 8~20자")
        @NotNull(message = "비밀번호를 입력해 주세요.")
        @Pattern(regexp = MemberPatterns.PASSWORD, message = MemberPatterns.PASSWORD_MESSAGE)
        String password,

        @Schema(example = "홍길동")
        @NotBlank(message = "이름을 입력해 주세요.")
        @Size(max = 30, message = "이름은 30자 이하로 입력해 주세요.")
        String name,

        @Schema(example = "길동이")
        @NotBlank(message = "닉네임을 입력해 주세요.")
        @Size(max = 20, message = "닉네임은 20자 이하로 입력해 주세요.")
        String nickname,

        @Schema(example = "010-1234-5678", description = "선택 입력")
        @Pattern(regexp = MemberPatterns.PHONE, message = MemberPatterns.PHONE_MESSAGE)
        String phone
) {
}
