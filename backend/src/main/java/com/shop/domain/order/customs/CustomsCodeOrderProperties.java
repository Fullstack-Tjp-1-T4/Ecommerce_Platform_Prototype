package com.shop.domain.order.customs;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 주문의 개인통관고유부호 정책 (app.order.customs-code-*).
 *
 * @param customsCodeRequired  true면 주문 때 필수 (없으면 ORDER_010). 프론트 입력칸 전이라 기본 false
 * @param customsCodeRetention 보관 기간이 지난 통관부호 삭제 스케줄러
 */
@ConfigurationProperties("app.order")
public record CustomsCodeOrderProperties(
        @DefaultValue("false") boolean customsCodeRequired,
        @DefaultValue Retention customsCodeRetention) {

    /**
     * @param enabled 스케줄러 켜기 (기본 true, CUSTOMS_CODE_RETENTION_ENABLED)
     * @param cron    실행 시각 (기본 매일 04:00, 03:00 자동 구매 확정 다음)
     * @param period  결제·확정 주문의 보관 기간. 남은 상품의 마지막 배송 완료 시각부터 센다 (기본 30일)
     */
    public record Retention(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("0 0 4 * * *") String cron,
            @DefaultValue("P30D") Duration period) {
    }
}
