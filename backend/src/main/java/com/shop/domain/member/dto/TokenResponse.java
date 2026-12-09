package com.shop.domain.member.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record TokenResponse(
        @Schema(example = "Bearer")
        String grantType,
        String accessToken,
        String refreshToken,
        @Schema(description = "Access Token 만료 시각 (epoch milliseconds)", example = "1764730800000")
        Long accessTokenExpiresIn
) {
    public static TokenResponse of(String accessToken, String refreshToken, long accessTokenExpiresIn) {
        return new TokenResponse("Bearer", accessToken, refreshToken, accessTokenExpiresIn);
    }
}
