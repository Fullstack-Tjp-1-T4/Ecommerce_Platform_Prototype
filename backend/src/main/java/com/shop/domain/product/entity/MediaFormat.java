package com.shop.domain.product.entity;

import java.util.Arrays;

/**
 * 음반 형식 (가격·배송비 표의 기준). 외부(Discogs) 형식 이름과 연결한다.
 * Vinyl·CD·Cassette 밖의 이름이거나 형식을 모르면 OTHER. (백엔드B)
 */
public enum MediaFormat {
    /** LP (Discogs "Vinyl") */
    VINYL("Vinyl"),
    CD("CD"),
    /** 카세트 */
    CASSETTE("Cassette"),
    /** 그 외 (형식 정보가 없는 상품 포함) */
    OTHER(null);

    private final String externalName;

    MediaFormat(String externalName) {
        this.externalName = externalName;
    }

    /** 외부 형식 이름 → 형식 (대소문자 무시). 모르는 이름이면 OTHER */
    public static MediaFormat fromExternalName(String name) {
        if (name == null) {
            return OTHER;
        }
        String trimmed = name.trim();
        return Arrays.stream(values())
                .filter(f -> f.externalName != null && f.externalName.equalsIgnoreCase(trimmed))
                .findFirst()
                .orElse(OTHER);
    }
}
