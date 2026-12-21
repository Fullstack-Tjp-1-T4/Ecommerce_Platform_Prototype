package com.shop.domain.product.service;

import com.shop.domain.product.dto.OriginCountryResponse;
import com.shop.domain.product.repository.OriginCountryCount;
import java.text.Collator;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;

/**
 * DB에서 원산지 값 그대로 센 상품 수를 원산지 목록으로 합친다.
 * <ul>
 *   <li>앞뒤 공백을 지운 값이 비어 있으면 뺀다</li>
 *   <li>앞뒤 공백을 지우고 소문자로 바꾼 값이 같으면 한 항목으로 합치고 상품 수를 더한다
 *       (상품 목록 country 필터의 비교 기준과 같다). 가운데 띄어쓰기가 다른 값은 합치지 않는다</li>
 *   <li>보여 줄 이름은 상품 수가 가장 많은 표기, 같으면 가나다순으로 앞선 표기</li>
 *   <li>목록은 이름 가나다순 (한국어 Collator: 영문이 한글보다 앞, 대소문자·띄어쓰기·기호는 거의 무시하고 비교)</li>
 * </ul>
 * MySQL(utf8mb4_0900_ai_ci)은 GROUP BY에서 대소문자만 다른 값을 이미 한 줄로 묶어 그중 한 표기를 주므로,
 * 그때는 보여 줄 이름이 DB가 고른 표기가 된다 (상품 수는 같다).
 */
final class OriginCountryMerger {

    private OriginCountryMerger() {
    }

    static List<OriginCountryResponse> merge(List<OriginCountryCount> rows) {
        Comparator<String> byKoreanName = koreanOrder();
        Map<String, Map<String, Long>> variantsByKey = new HashMap<>();
        for (OriginCountryCount row : rows) {
            if (row.originCountry() == null || row.originCountry().isBlank()) {
                continue;
            }
            String trimmed = row.originCountry().trim();
            variantsByKey.computeIfAbsent(trimmed.toLowerCase(Locale.ROOT), key -> new HashMap<>())
                    .merge(trimmed, row.productCount(), Long::sum);
        }
        return variantsByKey.values().stream()
                .map(variants -> new OriginCountryResponse(displayName(variants, byKoreanName),
                        variants.values().stream().mapToLong(Long::longValue).sum()))
                .sorted(Comparator.comparing(OriginCountryResponse::name, byKoreanName))
                .toList();
    }

    private static String displayName(Map<String, Long> variants, Comparator<String> byKoreanName) {
        return variants.entrySet().stream()
                .min(Comparator.comparing(Entry<String, Long>::getValue, Comparator.reverseOrder())
                        .thenComparing(Entry::getKey, byKoreanName))
                .orElseThrow()
                .getKey();
    }

    /** 한국어 가나다순. Collator가 같다고 보는 서로 다른 문자열은 문자 코드 순으로 정해 순서를 늘 같게 한다 */
    private static Comparator<String> koreanOrder() {
        Collator collator = Collator.getInstance(Locale.KOREAN);
        return Comparator.<String, String>comparing(name -> name, collator)
                .thenComparing(Comparator.naturalOrder());
    }
}
