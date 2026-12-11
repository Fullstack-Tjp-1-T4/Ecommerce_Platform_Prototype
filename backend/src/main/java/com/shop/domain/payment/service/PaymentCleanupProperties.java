package com.shop.domain.payment.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 결제 대기·보상 미완료 주문 정리 설정 (app.order.cleanup). 값을 넣지 않으면 아래 기본값을 쓴다.
 * 실행 주기는 app.order.cleanup-cron(기본 10분마다)으로 바꾼다.
 *
 * @param pendingExpireAfter 결제 대기(PENDING) 주문을 정리하기까지의 시간.
 *                           토스는 결제 인증 후 10분 안에 승인해야 하고, 30분이 지나면 결제가 EXPIRED가 되므로 30분으로 둔다
 * @param maxAttempts        주문 1건당 정리 최대 시도 횟수. 다 실패하면 ERROR 로그를 남기고 정리 대상에서 뺀다
 */
@ConfigurationProperties(prefix = "app.order.cleanup")
public record PaymentCleanupProperties(
        @DefaultValue("30m") Duration pendingExpireAfter,
        @DefaultValue("5") int maxAttempts) {
}
