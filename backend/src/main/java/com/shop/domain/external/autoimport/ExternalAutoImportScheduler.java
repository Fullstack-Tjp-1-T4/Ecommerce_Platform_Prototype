package com.shop.domain.external.autoimport;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 외부 상품 자동 가져오기 스케줄러 (상품 저장까지, 공동구매는 열지 않음): 서버 시작 5분 뒤 1번, 그 뒤 앞 실행이 끝나고 6시간마다 1번.
 * EXTERNAL_AUTO_IMPORT_ENABLED=false(기본)면 실행돼도 바로 돌아온다.
 * 스케줄러 자체는 OrderSchedulingConfig(@EnableScheduling, test 프로필 제외)로 켜진다.
 */
@Component
@RequiredArgsConstructor
public class ExternalAutoImportScheduler {

    private final ExternalAutoImportService autoImportService;

    @Scheduled(initialDelayString = "${app.external-auto-import.initial-delay:PT5M}",
            fixedDelayString = "${app.external-auto-import.interval:PT6H}")
    public void run() {
        autoImportService.runOnce();
    }
}
