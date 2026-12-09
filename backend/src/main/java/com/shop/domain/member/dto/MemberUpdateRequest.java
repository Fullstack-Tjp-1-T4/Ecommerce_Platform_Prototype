package com.shop.domain.member.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 내 정보 수정. 바꾸지 않을 값은 보내지 않거나 null로 보낸다.
 * nickname, phone만 받는다. email·role·password 등 다른 값은 보내도 무시된다.
 */
public record MemberUpdateRequest(
        @Schema(example = "새닉네임")
        @Size(min = 1, max = 20, message = "닉네임은 1~20자로 입력해 주세요.")
        @Pattern(regexp = ".*\\S.*", message = "닉네임은 공백만으로 만들 수 없습니다.")
        String nickname,

        @Schema(example = "010-1234-5678")
        @Pattern(regexp = MemberPatterns.PHONE, message = MemberPatterns.PHONE_MESSAGE)
        String phone
) {
}
