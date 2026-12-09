package com.shop.domain.category.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 카테고리 등록 요청 (관리자). 앞뒤 공백은 빼고 저장한다. */
public record CategoryCreateRequest(
        @Schema(example = "스포츠", description = "1~50자. 같은 이름(대소문자·앞뒤 공백 무시)이 있으면 409 CATEGORY_002")
        @NotNull(message = "카테고리 이름을 입력해 주세요.")
        @Size(min = 1, max = 50, message = "카테고리 이름은 1~50자로 입력해 주세요.")
        @Pattern(regexp = ".*\\S.*", message = "카테고리 이름은 공백만으로 만들 수 없습니다.")
        String name
) {
}
