package com.shop.domain.groupbuy.autoopen;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 공동구매 자동 오픈 스케줄러: 서버 시작 7분 뒤 1번, 그 뒤 앞 실행이 끝나고 10분마다 1번.
 * GROUP_BUY_AUTO_OPEN_ENABLED=false(기본)면 실행돼도 바로 돌아온다.
 * 스케줄러 자체는 OrderSchedulingConfig(@EnableScheduling, test 프로필 제외)로 켜진다.
 */
@Component
@RequiredArgsConstructor
public class GroupBuyAutoOpenScheduler {

    private final GroupBuyAutoOpenService autoOpenService;

    @Scheduled(initialDelayString = "${app.group-buy-auto-open.initial-delay:PT7M}",
            fixedDelayString = "${app.group-buy-auto-open.interval:PT10M}")
    public void run() {
        autoOpenService.runOnce();
    }
}
