package com.shop.domain.groupbuy.dto;

import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 인원 구간별 1인 배송비 한 줄 (구간 표 표시용) */
public record ShippingFeeTierResponse(
        @Schema(description = "구간 시작 인원", example = "10")
        int minParticipants,
        @Schema(description = "구간 끝 인원 (마지막 구간이면 null)", example = "19")
        Integer maxParticipants,
        @Schema(description = "이 구간의 1인 배송비(원)", example = "9000")
        int shippingFee
) {
    /** 10명 미만 / 10~19명 / 20명 이상 세 줄 */
    public static List<ShippingFeeTierResponse> listOf(ShippingFeeTiers tiers) {
        return List.of(
                new ShippingFeeTierResponse(1, ShippingFeeTiers.TIER2_MIN_PARTICIPANTS - 1, tiers.tier1()),
                new ShippingFeeTierResponse(ShippingFeeTiers.TIER2_MIN_PARTICIPANTS,
                        ShippingFeeTiers.TIER3_MIN_PARTICIPANTS - 1, tiers.tier2()),
                new ShippingFeeTierResponse(ShippingFeeTiers.TIER3_MIN_PARTICIPANTS, null, tiers.tier3()));
    }
}
