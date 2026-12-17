package com.shop.domain.member.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record TokenResponse(
        @Schema(example = "Bearer")
        String grantType,
        String accessToken,
        String refreshToken,
        @Schema(description = "Access Token 만료 시각 (epoch milliseconds)", example = "1764730800000")
        Long accessTokenExpiresIn,
        @Schema(description = "Refresh Token 만료 시각 (epoch milliseconds). 로그인 상태 유지 안 함은 30분, 유지는 7일 뒤 (재발급할 때마다 다시 늘어남)",
                example = "1764732600000")
        Long refreshTokenExpiresIn
) {
    public static TokenResponse of(String accessToken, String refreshToken, long accessTokenExpiresIn,
                                   long refreshTokenExpiresIn) {
        return new TokenResponse("Bearer", accessToken, refreshToken, accessTokenExpiresIn, refreshTokenExpiresIn);
    }
}
