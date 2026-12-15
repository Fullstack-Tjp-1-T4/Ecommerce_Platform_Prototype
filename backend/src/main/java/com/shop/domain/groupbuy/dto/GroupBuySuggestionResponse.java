package com.shop.domain.groupbuy.dto;

import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.groupbuy.policy.GroupBuyPricingPolicy.Terms;
import com.shop.domain.product.entity.MediaFormat;
import com.shop.domain.product.entity.MediaInfo;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/**
 * 공동구매 등록 추천값 (관리자 등록 화면 미리 채우기용). 값은 GroupBuyPricingPolicy 표로 계산한다.
 * 배송비는 #41 인원 구간 방식(10명 미만 / 10~19명 / 20명 이상)의 세 값이다. 그대로 등록 API에 보내거나 고쳐서 보내면 된다.
 */
public record GroupBuySuggestionResponse(
        @Schema(example = "12")
        Long productId,
        @Schema(description = "가격 계산에 쓴 형식 (형식 정보가 없으면 OTHER)", example = "VINYL")
        MediaFormat mediaFormat,
        @Schema(description = "장수", example = "2")
        int mediaQuantity,
        @Schema(description = "한정판·컬러 여부 (+10%)", example = "true")
        boolean limited,
        @Schema(description = "박스세트 여부 (기본가 x 2.5)", example = "false")
        boolean boxSet,
        @Schema(description = "고른 구간 (= 목표 인원)", example = "10")
        int tier,
        @Schema(description = "추천 가격(원, 100원 단위 반올림)", example = "63100")
        int itemPrice,
        @Schema(description = "고른 구간의 공동 배송 총액(원, 안내용)", example = "120000")
        int totalShippingFee,
        @Schema(description = "개별 배송비(원)", example = "25000")
        int soloShippingFee,
        @Schema(description = "참여 인원 10명 미만 1인 배송비(원) = 10명 총액 ÷ 10", example = "12000")
        int shippingFeeTier1,
        @Schema(description = "참여 인원 10~19명 1인 배송비(원) = 10명 총액 ÷ 10", example = "12000")
        int shippingFeeTier2,
        @Schema(description = "참여 인원 20명 이상 1인 배송비(원) = 20명 총액 ÷ 20", example = "9000")
        int shippingFeeTier3,
        @Schema(description = "목표 인원", example = "10")
        int targetCount,
        @Schema(description = "한정 수량 (목표 x 3)", example = "30")
        int maxCount,
        @Schema(description = "1인당 최대 구매 수량", example = "3")
        int maxPerMember,
        @Schema(description = "시작 일시 (지금)", example = "2026-12-15T10:00:00")
        LocalDateTime startAt,
        @Schema(description = "종료 일시 (지금 + 14일)", example = "2026-12-29T10:00:00")
        LocalDateTime endAt
) {
    public static GroupBuySuggestionResponse of(Long productId, MediaInfo media, Terms terms, LocalDateTime startAt,
                                                LocalDateTime endAt) {
        ShippingFeeTiers tiers = terms.shippingFeeTiers();
        return new GroupBuySuggestionResponse(productId, media.format(), media.quantity(), media.limited(),
                media.boxSet(), terms.targetCount(), terms.itemPrice(), terms.totalShippingFee(),
                terms.soloShippingFee(), tiers.tier1(), tiers.tier2(), tiers.tier3(), terms.targetCount(),
                terms.maxCount(),
                terms.maxPerMember(), startAt, endAt);
    }
}
