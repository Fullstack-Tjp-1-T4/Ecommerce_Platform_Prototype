package com.shop.domain.external.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 외부 상품 검색 목록의 한 항목 (가격 없음: 가격은 단건 상세에서만)
 * <p>
 * 이미지·가격은 Discogs Restricted Data라 상품으로 저장하거나 고객 화면에 노출하지 않음.
 * 저장 대상은 CC0 필드(이름·형식·국가·연도·레이블)와 externalId·sourceUrl만.
 * (Discogs API 이용 약관, docs/external-product-guide.md)
 */
public record ExternalProductSummary(
        @Schema(description = "외부 상품 ID (Discogs release ID)", example = "104277")
        String externalId,
        @Schema(description = "상품명 \"아티스트 - 앨범\" (동명이인 꼬리표 \"(2)\" 등은 뗌)", example = "Cage - Radiohead")
        String name,
        @Schema(description = "대표 이미지 URL (Restricted Data: 관리자 참고용, 저장·고객 노출 금지)", example = "https://i.discogs.com/...")
        String imageUrl,
        @Schema(description = "발매 국가 원문", example = "US")
        String country,
        @Schema(description = "공동구매 originCountry용 한글 국가명 (매핑에 없으면 원문)", example = "미국")
        String originCountry,
        @Schema(description = "형식 문자열", example = "Vinyl, LP, Limited Edition")
        String format,
        @Schema(description = "이미 우리 상품으로 가져왔는지 (중복 등록 방지)", example = "false")
        boolean imported,
        @Schema(description = "가져온 상품의 productId (가져오지 않았으면 null)", example = "12", nullable = true)
        Long productId
) {
    /** 외부 API에서 막 읽은 항목 (가져오기 여부는 서비스가 withImport로 채운다) */
    public static ExternalProductSummary of(String externalId, String name, String imageUrl, String country,
                                            String originCountry, String format) {
        return new ExternalProductSummary(externalId, name, imageUrl, country, originCountry, format, false, null);
    }

    public ExternalProductSummary withImport(Long importedProductId) {
        return new ExternalProductSummary(externalId, name, imageUrl, country, originCountry, format,
                importedProductId != null, importedProductId);
    }
}
