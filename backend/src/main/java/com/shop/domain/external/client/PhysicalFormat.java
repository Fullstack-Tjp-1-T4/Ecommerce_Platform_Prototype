package com.shop.domain.external.client;

import com.shop.global.exception.CommonErrorCode;
import com.shop.global.exception.CustomException;
import java.util.Arrays;
import java.util.stream.Collectors;

/** 미리보기에서 허용하는 실물 형식. 값(label)은 Discogs formats[].name과 같다. */
public enum PhysicalFormat {

    VINYL("Vinyl"),
    CD("CD"),
    CASSETTE("Cassette");

    /** 디지털 음원 형식 이름 (이 형식이 하나라도 있으면 제외) */
    public static final String DIGITAL = "File";

    private final String label;

    PhysicalFormat(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static boolean isAllowedName(String name) {
        return Arrays.stream(values()).anyMatch(f -> f.label.equalsIgnoreCase(name));
    }

    /** 요청 파라미터 → 형식. 비어 있으면 기본 Vinyl, 허용값이 아니면 COMMON_001 (대소문자 무시) */
    public static PhysicalFormat from(String value) {
        if (value == null || value.isBlank()) {
            return VINYL;
        }
        return Arrays.stream(values())
                .filter(f -> f.label.equalsIgnoreCase(value.trim()))
                .findFirst()
                .orElseThrow(() -> new CustomException(CommonErrorCode.INVALID_INPUT,
                        "format: 형식은 " + Arrays.stream(values()).map(PhysicalFormat::label)
                                .collect(Collectors.joining(", ")) + " 중 하나여야 합니다."));
    }
}
