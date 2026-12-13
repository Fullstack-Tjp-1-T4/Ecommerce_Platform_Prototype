package com.shop.domain.external.refresh;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 외부 상품 갱신 설정 (application.yml의 app.external-product-refresh).
 * enabled(EXTERNAL_PRODUCT_REFRESH_ENABLED)는 기본 false. 자동 가져오기(EXTERNAL_AUTO_IMPORT_ENABLED)와 따로 켠다.
 * <p>
 * Discogs 약관: 고객에게 보여 주는 데이터는 6시간 안에 갱신. 1시간마다 refreshAfter(5시간)보다 오래된 상품을
 * maxProductsPerRun개씩 다시 읽어서, 한 상품이 6시간을 넘기기 전에 갱신되게 한다.
 * 한 번에 다룰 수 있는 양은 maxProductsPerRun × (6시간 / interval) = 기본 60개. 넘으면 staleWarningAfter 경고 로그가 남는다.
 */
@ConfigurationProperties(prefix = "app.external-product-refresh")
public record ExternalProductRefreshProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("PT10M") Duration initialDelay,
        @DefaultValue("PT1H") Duration interval,
        @DefaultValue("10") int maxProductsPerRun,
        @DefaultValue("10") int maxCallsPerRun,
        /** 마지막 갱신이 이보다 오래되면 다시 읽는다 */
        @DefaultValue("PT5H") Duration refreshAfter,
        /** 마지막 갱신이 이보다 오래된 상품이 있으면 경고 로그 (약관 한도) */
        @DefaultValue("PT6H") Duration staleWarningAfter,
        /** 실제 HTTP 404가 이만큼 연속이면 외부에서 없어진 것으로 본다 */
        @DefaultValue("2") int goneAfterNotFound,
        /** 한 번 실행에 갱신 줄을 새로 만들어 줄 기존 외부 상품 수 (DB만, 외부 호출 없음) */
        @DefaultValue("100") int backfillPerRun) {
}
