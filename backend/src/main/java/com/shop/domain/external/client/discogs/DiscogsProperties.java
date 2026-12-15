package com.shop.domain.external.client.discogs;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Discogs API 설정 (application.yml의 app.external-product.discogs).
 * token은 backend/.env의 DISCOGS_TOKEN에서 읽는다. 비어 있어도 서버는 뜨고, 조회할 때 EXTERNAL_004가 난다.
 * Discogs 요청 한도는 인증 요청 기준 분당 60회라서 requestsPerMinute 기본값도 60이다.
 */
@ConfigurationProperties(prefix = "app.external-product.discogs")
public record DiscogsProperties(
        String token,
        @DefaultValue("https://api.discogs.com") String baseUrl,
        @DefaultValue("Team4GroupBuy/1.0 +https://team4-shop.duckdns.org") String userAgent,
        @DefaultValue("3s") Duration connectTimeout,
        @DefaultValue("5s") Duration readTimeout,
        @DefaultValue("20") int perPage,
        @DefaultValue("60") int requestsPerMinute) {

    public boolean hasToken() {
        return token != null && !token.isBlank();
    }

    /** 로그에 토큰이 찍히지 않게 가린다. */
    @Override
    public String toString() {
        return "DiscogsProperties[token=" + (hasToken() ? "****" : "(비어 있음)") + ", baseUrl=" + baseUrl
                + ", userAgent=" + userAgent + ", connectTimeout=" + connectTimeout + ", readTimeout=" + readTimeout
                + ", perPage=" + perPage + ", requestsPerMinute=" + requestsPerMinute + "]";
    }
}
