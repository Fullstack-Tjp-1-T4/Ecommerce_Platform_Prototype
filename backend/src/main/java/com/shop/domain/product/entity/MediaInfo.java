package com.shop.domain.product.entity;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 가격 계산에 쓰는 음반 형식 정보 (값 객체). 가격·배송비 표는 GroupBuyPricingPolicy에 있다.
 *
 * @param format   기준 형식 (형식이 섞이면 첫 형식)
 * @param quantity 기준 형식의 장수 (1 이상)
 * @param limited  한정판(Limited Edition)이거나 컬러 음반이면 true
 * @param boxSet   박스세트면 true
 */
public record MediaInfo(MediaFormat format, int quantity, boolean limited, boolean boxSet) {

    /** 형식 정보가 없는 상품 (직접 등록한 상품, 이 기능 전에 가져온 상품): 그 외 형식 1장 */
    public static final MediaInfo UNKNOWN = new MediaInfo(MediaFormat.OTHER, 1, false, false);

    /** 박스세트 형식 이름 (Discogs formats[].name) */
    public static final String BOX_SET = "Box Set";
    static final String LIMITED_EDITION = "Limited Edition";
    /** 장수 상한 (잘못된 외부 값으로 가격이 터무니없이 커지지 않게) */
    static final int MAX_QUANTITY = 99;

    /**
     * 컬러 음반 판단. Discogs에는 "Colored" 같은 표준 설명이 없고 색은 자유 입력칸(text)에 "Red Marbled"처럼 들어온다.
     * 그래서 text에 색 단어가 있으면 컬러로 본다. 검정(black)은 일반 음반이라 넣지 않고, "White Label"(홍보용 음반)은 뺀다.
     */
    private static final Pattern COLOR_WORDS = Pattern.compile("(?i)\\b(colou?r(ed|s)?|red|blue|green|yellow|orange|"
            + "purple|violet|pink|white(?!\\s+label)|clear|transparent|translucent|marbled?|splatter(ed)?|gold|silver|"
            + "smoke|smoky|swirl|gr[ae]y|brown|cyan|magenta|teal|turquoise|aqua|crystal|neon)\\b");

    public MediaInfo {
        if (format == null) {
            format = MediaFormat.OTHER;
        }
        quantity = Math.min(Math.max(quantity, 1), MAX_QUANTITY);
    }

    /**
     * 외부 형식 목록 → 형식 정보.
     * <ul>
     *   <li>박스세트: "Box Set" 항목이 하나라도 있으면</li>
     *   <li>기준 형식: Box Set이 아닌 첫 항목 (형식이 섞이면 첫 형식). 없으면 그 외</li>
     *   <li>장수: 기준 형식과 이름이 같은 항목들의 장수 합</li>
     *   <li>한정: 어느 항목이든 설명에 Limited Edition(또는 Colored·Coloured)이 있거나 자유 입력칸에 색 단어가 있으면</li>
     * </ul>
     * 비어 있으면 UNKNOWN.
     */
    public static MediaInfo of(List<ReleaseFormat> formats) {
        if (formats == null || formats.isEmpty()) {
            return UNKNOWN;
        }
        List<ReleaseFormat> entries = formats.stream().filter(Objects::nonNull).toList();
        boolean boxSet = entries.stream().anyMatch(f -> isBoxSet(f.name()));
        ReleaseFormat primary = entries.stream().filter(f -> !isBoxSet(f.name()) && f.name() != null)
                .findFirst().orElse(null);
        MediaFormat format = primary == null ? MediaFormat.OTHER : MediaFormat.fromExternalName(primary.name());
        int quantity = primary == null ? 1 : entries.stream()
                .filter(f -> primary.name().equalsIgnoreCase(f.name()))
                .mapToInt(ReleaseFormat::quantity)
                .reduce(0, (a, b) -> Math.min(a + b, MAX_QUANTITY));
        boolean limited = entries.stream().anyMatch(MediaInfo::isLimitedOrColored);
        return new MediaInfo(format, quantity, limited, boxSet);
    }

    public static boolean isBoxSet(String name) {
        return name != null && BOX_SET.equalsIgnoreCase(name.trim());
    }

    private static boolean isLimitedOrColored(ReleaseFormat format) {
        boolean byDescription = format.descriptions().stream().map(String::trim).anyMatch(d ->
                d.equalsIgnoreCase(LIMITED_EDITION) || d.equalsIgnoreCase("Colored") || d.equalsIgnoreCase("Coloured"));
        return byDescription || isColored(format.text());
    }

    static boolean isColored(String text) {
        return text != null && COLOR_WORDS.matcher(text).find();
    }
}
