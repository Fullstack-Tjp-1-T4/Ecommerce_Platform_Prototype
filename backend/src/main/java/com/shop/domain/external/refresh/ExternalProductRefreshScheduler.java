package com.shop.domain.external.refresh;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 외부 상품 갱신 스케줄러: 서버 시작 10분 뒤 1번, 그 뒤 앞 실행이 끝나고 1시간마다.
 * EXTERNAL_PRODUCT_REFRESH_ENABLED=false(기본)면 실행돼도 바로 돌아온다.
 * 스케줄러 자체는 OrderSchedulingConfig(@EnableScheduling, test 프로필 제외)로 켜진다.
 */
@Component
@RequiredArgsConstructor
public class ExternalProductRefreshScheduler {

    private final ExternalProductRefreshService refreshService;

    @Scheduled(initialDelayString = "${app.external-product-refresh.initial-delay:PT10M}",
            fixedDelayString = "${app.external-product-refresh.interval:PT1H}")
    public void run() {
        refreshService.runOnce();
    }
}
