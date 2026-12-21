package com.shop.domain.member.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 계정 찾기 요청. 이메일이 주소·접속 기록에 남지 않게 POST 본문으로 받는다 */
public record FindAccountRequest(
        @Schema(example = "user@example.com")
        @NotBlank(message = "이메일을 입력해 주세요.")
        @Email(message = "이메일 형식이 올바르지 않습니다.")
        @Size(max = 100, message = "이메일은 100자 이하로 입력해 주세요.")
        String email) {

    /** 앞뒤 공백은 지우고 형식 검사 */
    public FindAccountRequest {
        email = email == null ? null : email.strip();
    }

    /** 이메일 원문이 로그·예외 메시지에 나오지 않게 */
    @Override
    public String toString() {
        return "FindAccountRequest[email=" + com.shop.global.log.LogMasking.email(email) + "]";
    }
}
