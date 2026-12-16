package com.shop.domain.member.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 소셜 로그인: 구글·카카오가 콜백 주소로 돌려준 인가 코드와, 그때 쓴 콜백 주소 */
public record SocialLoginRequest(
        @Schema(description = "구글·카카오 인가 코드 (콜백 주소의 code)")
        @NotBlank(message = "인가 코드가 없습니다.")
        @Size(max = 2048, message = "인가 코드가 너무 깁니다.")
        String code,

        @Schema(example = "https://team4-shop.duckdns.org/oauth/google/callback",
                description = "로그인을 시작할 때 쓴 콜백 주소 (허용 목록에 있어야 함)")
        @NotBlank(message = "redirectUri가 없습니다.")
        @Size(max = 300, message = "redirectUri가 너무 깁니다.")
        String redirectUri
) {
    /** 인가 코드가 로그에 찍히지 않게 */
    @Override
    public String toString() {
        return "SocialLoginRequest[redirectUri=" + redirectUri + "]";
    }
}
