package com.shop.domain.external.dto;

import com.shop.domain.product.entity.ReleaseFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;

/**
 * 외부 상품 단건 상세 (관리자 미리보기·공동구매 등록 참고용)
 * <p>
 * 이미지·가격은 Discogs Restricted Data라 상품으로 저장하거나 고객 화면에 노출하지 않음.
 * 저장 대상은 CC0 필드(이름·형식·국가·연도·레이블)와 externalId·sourceUrl만.
 * formats(형식·장수·설명, CC0)는 공동구매 가격 계산용으로 상품에 형식 정보(MediaInfo)로 저장한다. (백엔드B)
 * (Discogs API 이용 약관, docs/external-product-guide.md)
 */
public record ExternalProductDetail(
        @Schema(description = "외부 소스 이름", example = "discogs")
        String source,
        @Schema(description = "외부 상품 ID (Discogs release ID)", example = "104277")
        String externalId,
        @Schema(description = "상품명 \"아티스트 - 앨범\"", example = "Cage - Radiohead")
        String name,
        @Schema(description = "대표 이미지 URL (Restricted Data: 관리자 참고용, 저장·고객 노출 금지)", example = "https://i.discogs.com/...")
        String imageUrl,
        @Schema(description = "이미지 URL 전체, 대표 이미지가 맨 앞 (Restricted Data: 관리자 참고용, 저장·고객 노출 금지)")
        List<String> imageUrls,
        @Schema(description = "발매 국가 원문", example = "US")
        String country,
        @Schema(description = "공동구매 originCountry용 한글 국가명 (매핑에 없으면 원문)", example = "미국")
        String originCountry,
        @Schema(description = "형식 문자열", example = "Vinyl, 12\"")
        String format,
        @Schema(description = "참고 가격 (USD, Discogs 마켓 최저가). 매물이 없으면 null. 원화 판매가가 아니다. "
                + "Restricted Data: 관리자 참고용, 저장·고객 노출 금지",
                example = "20.78", nullable = true)
        BigDecimal referencePriceUsd,
        @Schema(description = "Discogs 마켓에 올라온 매물 수 (Restricted Data: 관리자 참고용, 저장·고객 노출 금지)", example = "17", nullable = true)
        Integer numForSale,
        @Schema(description = "예상 무게 (그램, 배송비 참고용. 저장하지 않음)", example = "230", nullable = true)
        Integer estimatedWeightGrams,
        @Schema(description = "발매 연도 (모르면 null)", example = "1997", nullable = true)
        Integer releaseYear,
        @Schema(description = "레이블 이름", example = "[\"Fondle 'Em Records\"]")
        List<String> labels,
        @Schema(description = "외부 사이트 상품 페이지. 출처 표시 \"Data provided by Discogs.\"의 링크(nofollow 없이)로 쓰고, 저장 대상",
                example = "https://www.discogs.com/release/104277-Cage-Radiohead")
        String sourceUrl,
        @Schema(description = "이미 우리 상품으로 가져왔는지", example = "false")
        boolean imported,
        @Schema(description = "가져온 상품의 productId (가져오지 않았으면 null)", example = "12", nullable = true)
        Long productId,
        @Schema(description = "형식 목록 (Discogs formats[]: 이름·장수·설명·자유 입력 설명). 공동구매 가격 계산에 쓴다")
        List<ReleaseFormat> formats
) {
    public ExternalProductDetail {
        formats = formats == null ? List.of() : List.copyOf(formats);
    }

    /** 형식 목록 없이 만든다 (형식 목록이 필요 없는 곳·기존 테스트용) */
    public ExternalProductDetail(String source, String externalId, String name, String imageUrl, List<String> imageUrls,
                                 String country, String originCountry, String format, BigDecimal referencePriceUsd,
                                 Integer numForSale, Integer estimatedWeightGrams, Integer releaseYear,
                                 List<String> labels, String sourceUrl, boolean imported, Long productId) {
        this(source, externalId, name, imageUrl, imageUrls, country, originCountry, format, referencePriceUsd,
                numForSale, estimatedWeightGrams, releaseYear, labels, sourceUrl, imported, productId, List.of());
    }

    public ExternalProductDetail withImport(Long importedProductId) {
        return new ExternalProductDetail(source, externalId, name, imageUrl, imageUrls, country, originCountry, format,
                referencePriceUsd, numForSale, estimatedWeightGrams, releaseYear, labels, sourceUrl,
                importedProductId != null, importedProductId, formats);
    }
}
