package com.shop.domain.order.dto;

import com.shop.domain.order.entity.Carrier;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 운송장 일괄 등록·수정 (관리자). 보낸 줄만 덮어쓰고, 안 보낸 줄은 그대로 둔다 */
public record TrackingRegisterRequest(
        @Schema(description = "주문 상품별 택배사·운송장 번호 (한 번에 최대 " + TrackingRegisterRequest.MAX_ITEMS + "줄)")
        @NotEmpty(message = "운송장을 1줄 이상 보내 주세요.")
        @Size(max = TrackingRegisterRequest.MAX_ITEMS,
                message = "한 번에 " + TrackingRegisterRequest.MAX_ITEMS + "줄까지 보낼 수 있습니다.")
        List<@NotNull(message = "비어 있는 줄입니다.") @Valid Item> items
) {

    public static final int MAX_ITEMS = 1000;

    public record Item(
            @Schema(description = "주문 상품 ID (GET /api/admin/group-buys/{groupBuyId}/shipments의 orderItemId)",
                    example = "101")
            @NotNull(message = "orderItemId를 입력해 주세요.")
            Long orderItemId,

            @Schema(description = "택배사 코드", example = "CJ_LOGISTICS")
            @NotNull(message = "택배사를 선택해 주세요.")
            Carrier carrier,

            @Schema(description = "운송장 번호. 숫자 9~14자리 (하이픈·공백은 지우고 저장)", example = "6012-3456-7890")
            @NotBlank(message = "운송장 번호를 입력해 주세요.")
            @Size(max = 40, message = "운송장 번호는 숫자 9~14자리로 입력해 주세요.")
            @Pattern(regexp = "^[\\s-]*(\\d[\\s-]*){9,14}$", message = "운송장 번호는 숫자 9~14자리로 입력해 주세요.")
            String trackingNumber
    ) {
    }
}
