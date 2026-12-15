package com.shop.domain.groupbuy.autoopen;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 공동구매 자동 오픈 설정 (application.yml의 app.group-buy-auto-open).
 * enabled(GROUP_BUY_AUTO_OPEN_ENABLED)는 기본 false.
 *
 * @param enabled      켜기
 * @param initialDelay 서버 시작 후 첫 실행까지
 * @param interval     실행 간격 (앞 실행이 끝난 뒤부터)
 * @param maxPerRun    한 번에 확인하는 최대 상품 수
 */
@ConfigurationProperties(prefix = "app.group-buy-auto-open")
public record GroupBuyAutoOpenProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("PT7M") Duration initialDelay,
        @DefaultValue("PT10M") Duration interval,
        @DefaultValue("20") int maxPerRun) {

    public GroupBuyAutoOpenProperties {
        if (maxPerRun < 1) {
            throw new IllegalArgumentException("app.group-buy-auto-open.max-per-run은 1 이상이어야 합니다: " + maxPerRun);
        }
    }
}
