package com.shop.domain.external.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 외부 상품 연동 설정 (application.yml의 app.external-product).
 * source: 쓸 외부 API (EXTERNAL_PRODUCT_SOURCE, 기본 discogs). ExternalProductClient.source()와 비교한다.
 * 상세 응답은 detailCacheTtl 동안 서버 메모리에 캐시해서 같은 상품을 반복 호출하지 않는다.
 */
@ConfigurationProperties(prefix = "app.external-product")
public record ExternalProductProperties(
        @DefaultValue("discogs") String source,
        @DefaultValue("10m") Duration detailCacheTtl,
        @DefaultValue("500") int detailCacheMaxSize) {
}
