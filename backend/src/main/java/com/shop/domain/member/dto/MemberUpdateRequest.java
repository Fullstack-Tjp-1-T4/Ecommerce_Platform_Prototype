package com.shop.domain.member.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 내 정보 수정. 바꾸지 않을 값은 보내지 않거나 null로 보낸다. */
public record MemberUpdateRequest(
        @Size(min = 1, max = 20, message = "닉네임은 1~20자로 입력해 주세요.")
        @Pattern(regexp = ".*\\S.*", message = "닉네임은 공백만으로 만들 수 없습니다.")
        String nickname,

        @Size(max = 20, message = "전화번호는 20자 이하로 입력해 주세요.")
        String phone
) {
}
