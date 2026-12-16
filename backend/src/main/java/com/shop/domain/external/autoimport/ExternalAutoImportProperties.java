package com.shop.domain.external.autoimport;

import com.shop.domain.external.client.PhysicalFormat;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 외부 상품 자동 가져오기 설정 (application.yml의 app.external-auto-import).
 * enabled(EXTERNAL_AUTO_IMPORT_ENABLED)는 기본 false. 운영 서버에서만 켠다.
 * <p>
 * 한 번 실행에 새로 저장하는 상품은 maxPerRun개까지, 자동 가져온 상품 전체는 maxTotalProducts개까지.
 * Discogs 호출은 maxCallsPerRun회까지만 쓴다 (관리자 미리보기와 같은 토큰으로 분당 60회를 나눠 쓰므로 여유를 남긴다).
 */
@ConfigurationProperties(prefix = "app.external-auto-import")
public record ExternalAutoImportProperties(
        @DefaultValue("false") boolean enabled,
        /** 서버 시작 후 첫 실행까지 */
        @DefaultValue("PT5M") Duration initialDelay,
        /** 실행 간격 (앞 실행이 끝난 뒤부터) */
        @DefaultValue("PT6H") Duration interval,
        @DefaultValue({"limited edition", "japan press", "anniversary edition", "colored vinyl"}) List<String> keywords,
        /** 돌려 가며 쓸 형식 (Vinyl·CD·Cassette) */
        @DefaultValue({"Vinyl", "CD", "Cassette"}) List<String> formats,
        @DefaultValue("5") int maxPerRun,
        @DefaultValue("40") int maxTotalProducts,
        @DefaultValue("15") int maxCallsPerRun,
        /** 키워드·형식 조합마다 넘겨 볼 검색 페이지 수 (0 ~ maxSearchPages-1) */
        @DefaultValue("5") int maxSearchPages,
        @DefaultValue("음반·미디어") String categoryName) {

    static final List<String> DEFAULT_KEYWORDS =
            List.of("limited edition", "japan press", "anniversary edition", "colored vinyl");
    static final List<String> DEFAULT_FORMATS = List.of("Vinyl", "CD", "Cassette");

    /** 비어 있으면(.env에 빈 값) 기본값을 쓰고, 형식이 Vinyl·CD·Cassette가 아니면 서버 시작 때 실패한다 */
    public ExternalAutoImportProperties {
        keywords = cleaned(keywords, DEFAULT_KEYWORDS);
        formats = cleaned(formats, DEFAULT_FORMATS);
        formats.forEach(PhysicalFormat::from);
    }

    private static List<String> cleaned(List<String> values, List<String> defaults) {
        List<String> result = values == null ? List.of()
                : values.stream().map(String::trim).filter(v -> !v.isEmpty()).distinct().toList();
        return result.isEmpty() ? defaults : result;
    }

    /** 실제 형식 목록 (설정 문자열 → enum) */
    public List<PhysicalFormat> physicalFormats() {
        return formats.stream().map(PhysicalFormat::from).toList();
    }
}
