package com.shop.domain.groupbuy.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

public record GroupBuyCreateRequest(
        @Schema(example = "1")
        @NotNull(message = "상품을 선택해 주세요.")
        Long productId,

        @Schema(example = "일본")
        @NotBlank(message = "원산지(구매 국가)를 입력해 주세요.")
        @Size(max = 50, message = "원산지는 50자 이하로 입력해 주세요.")
        String originCountry,

        @Schema(example = "89000", description = "상품 1개 가격(원)")
        @NotNull(message = "상품 가격을 입력해 주세요.")
        @Positive(message = "상품 가격은 0보다 커야 합니다.")
        Integer itemPrice,

        @Schema(example = "100000", description = "해외 배송비 총액(원, 안내용. 1인 배송비는 아래 구간별 배송비로 계산)")
        @NotNull(message = "배송비 총액을 입력해 주세요.")
        @PositiveOrZero(message = "배송비 총액은 0 이상이어야 합니다.")
        Integer totalShippingFee,

        @Schema(example = "30000", description = "혼자 살 때 배송비(원)")
        @NotNull(message = "개별 배송비를 입력해 주세요.")
        @PositiveOrZero(message = "개별 배송비는 0 이상이어야 합니다.")
        Integer soloShippingFee,

        @Schema(example = "12000", description = "참여 인원 10명 미만일 때 1인 배송비(원)")
        @NotNull(message = "10명 미만 구간 배송비를 입력해 주세요.")
        @PositiveOrZero(message = "구간 배송비는 0 이상이어야 합니다.")
        Integer shippingFeeTier1,

        @Schema(example = "9000", description = "참여 인원 10~19명일 때 1인 배송비(원, 10명 미만 구간 이하)")
        @NotNull(message = "10~19명 구간 배송비를 입력해 주세요.")
        @PositiveOrZero(message = "구간 배송비는 0 이상이어야 합니다.")
        Integer shippingFeeTier2,

        @Schema(example = "6000", description = "참여 인원 20명 이상일 때 1인 배송비(원, 10~19명 구간 이하)")
        @NotNull(message = "20명 이상 구간 배송비를 입력해 주세요.")
        @PositiveOrZero(message = "구간 배송비는 0 이상이어야 합니다.")
        Integer shippingFeeTier3,

        @Schema(example = "10", description = "목표 인원")
        @NotNull(message = "목표 인원을 입력해 주세요.")
        @Min(value = 2, message = "목표 인원은 2명 이상이어야 합니다.")
        Integer targetCount,

        @Schema(example = "30", description = "한정 수량 (목표 인원 이상)")
        @NotNull(message = "한정 수량을 입력해 주세요.")
        @Positive(message = "한정 수량은 0보다 커야 합니다.")
        Integer maxCount,

        @Schema(example = "3", description = "1인당 최대 구매 수량 (1 이상, 한정 수량 ÷ 목표 인원(내림) 이하)")
        @NotNull(message = "1인당 최대 구매 수량을 입력해 주세요.")
        @Min(value = 1, message = "1인당 최대 구매 수량은 1개 이상이어야 합니다.")
        Integer maxPerMember,

        @Schema(example = "2026-12-10T00:00:00")
        @NotNull(message = "시작 일시를 입력해 주세요.")
        LocalDateTime startAt,

        @Schema(example = "2026-12-24T23:59:59")
        @NotNull(message = "종료 일시를 입력해 주세요.")
        LocalDateTime endAt,

        @Schema(example = "true", defaultValue = "true",
                description = "제주·도서산간 배송 가능 여부 (선택, 빼면 true). 배송비 계산에는 영향 없음")
        Boolean remoteAreaShippable
) {
    /** remoteAreaShippable을 보내지 않으면(null) 배송 가능(true) */
    public GroupBuyCreateRequest {
        remoteAreaShippable = remoteAreaShippable == null ? Boolean.TRUE : remoteAreaShippable;
    }

    /** 제주·도서산간 여부 없이 만들기 (자동 오픈 등): 배송 가능(true) */
    public GroupBuyCreateRequest(Long productId, String originCountry, Integer itemPrice, Integer totalShippingFee,
                                 Integer soloShippingFee, Integer shippingFeeTier1, Integer shippingFeeTier2,
                                 Integer shippingFeeTier3, Integer targetCount, Integer maxCount,
                                 Integer maxPerMember, LocalDateTime startAt, LocalDateTime endAt) {
        this(productId, originCountry, itemPrice, totalShippingFee, soloShippingFee, shippingFeeTier1,
                shippingFeeTier2, shippingFeeTier3, targetCount, maxCount, maxPerMember, startAt, endAt, null);
    }
}
