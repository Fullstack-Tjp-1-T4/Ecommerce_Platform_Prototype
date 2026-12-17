package com.shop.domain.order.customs;

import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 개인통관고유부호 삭제 스케줄러: 매일 04:00 (app.order.customs-code-retention.cron).
 * CUSTOMS_CODE_RETENTION_ENABLED=false면 실행돼도 바로 돌아온다.
 * 스케줄러 자체는 OrderSchedulingConfig(@EnableScheduling, test 프로필 제외)로 켜진다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CustomsCodeRetentionScheduler {

    private final CustomsCodeRetentionService retentionService;
    private final CustomsCodeOrderProperties properties;
    private final Clock clock;

    @Scheduled(cron = "${app.order.customs-code-retention.cron:0 0 4 * * *}")
    public void run() {
        if (!properties.customsCodeRetention().enabled()) {
            return;
        }
        try {
            retentionService.purgeExpired(LocalDateTime.now(clock));
        } catch (RuntimeException e) {
            log.error("[개인통관고유부호] 보관 기간 지난 통관부호 삭제 실패 (다음 실행에서 다시 시도)", e);
        }
    }
}
