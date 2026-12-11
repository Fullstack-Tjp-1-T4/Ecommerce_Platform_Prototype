package com.shop.domain.external.client;

import java.util.Map;

/**
 * 외부 API의 발매 국가(영문) → 공동구매 originCountry(한글). 자주 나오는 값만 바꾸고 나머지는 원문 그대로 쓴다.
 */
public final class OriginCountries {

    private static final Map<String, String> KOREAN = Map.ofEntries(
            Map.entry("US", "미국"),
            Map.entry("USA", "미국"),
            Map.entry("Japan", "일본"),
            Map.entry("UK", "영국"),
            Map.entry("Germany", "독일"),
            Map.entry("France", "프랑스"),
            Map.entry("Europe", "유럽"),
            Map.entry("UK & Europe", "영국·유럽"),
            Map.entry("USA & Canada", "미국·캐나다"),
            Map.entry("Canada", "캐나다"),
            Map.entry("Italy", "이탈리아"),
            Map.entry("Netherlands", "네덜란드"),
            Map.entry("Spain", "스페인"),
            Map.entry("Sweden", "스웨덴"),
            Map.entry("Australia", "호주"),
            Map.entry("South Korea", "한국"),
            Map.entry("Russia", "러시아"),
            Map.entry("Brazil", "브라질"),
            Map.entry("Worldwide", "전 세계"));

    private OriginCountries() {
    }

    /** 매핑에 없으면 원문, 비어 있으면 null */
    public static String toKorean(String country) {
        if (country == null || country.isBlank()) {
            return null;
        }
        return KOREAN.getOrDefault(country.trim(), country.trim());
    }
}
