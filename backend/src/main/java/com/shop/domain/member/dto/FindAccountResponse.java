package com.shop.domain.member.dto;

import com.shop.domain.member.entity.AuthProvider;
import io.swagger.v3.oas.annotations.media.Schema;

/** 계정 찾기 응답: 가입 방법만. 이름·닉네임·가입일 등 다른 정보는 넣지 않는다 (필드 추가 금지) */
public record FindAccountResponse(
        @Schema(description = "가입 방법", example = "LOCAL")
        AuthProvider provider) {
}
