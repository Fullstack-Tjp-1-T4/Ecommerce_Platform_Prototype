package com.shop.domain.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/** 참여 취소 요청 (본문은 생략 가능) */
public record OrderCancelRequest(
        @Schema(description = "취소 사유 (선택, 비우면 '구매자 참여 취소'). 토스 환불 사유로도 쓴다.", example = "단순 변심")
        @Size(max = 200, message = "취소 사유는 200자 이하로 입력해 주세요.")
        String reason) {
}
