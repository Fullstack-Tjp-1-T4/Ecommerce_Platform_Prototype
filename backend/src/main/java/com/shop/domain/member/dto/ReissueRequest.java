package com.shop.domain.member.dto;

import jakarta.validation.constraints.NotBlank;

public record ReissueRequest(
        @NotBlank(message = "Refresh Token을 입력해 주세요.")
        String refreshToken
) {
}
