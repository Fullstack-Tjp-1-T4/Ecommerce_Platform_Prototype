package com.shop.domain.product.entity;

/**
 * 가격 계산에 쓰는 음반 형식 정보 (값 객체).
 *
 * @param format   기준 형식 (형식이 섞이면 첫 형식)
 * @param quantity 기준 형식의 장수 (1 이상)
 * @param limited  한정판(Limited Edition)이거나 컬러 음반이면 true
 * @param boxSet   박스세트면 true
 */
public record MediaInfo(MediaFormat format, int quantity, boolean limited, boolean boxSet) {

    /** 형식 정보가 없는 상품 (직접 등록한 상품, 이 기능 전에 가져온 상품): 그 외 형식 1장 */
    public static final MediaInfo UNKNOWN = new MediaInfo(MediaFormat.OTHER, 1, false, false);

    public MediaInfo {
        if (format == null) {
            format = MediaFormat.OTHER;
        }
        if (quantity < 1) {
            quantity = 1;
        }
    }
}
