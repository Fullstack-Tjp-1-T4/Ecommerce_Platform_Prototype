package com.shop.domain.order.scheduler;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 주문 스케줄러(@Scheduled)를 켠다. 테스트(test 프로필)에서는 끈다.
 * (테스트는 스케줄러가 부르는 서비스 메서드를 직접 호출해서 확인한다)
 */
@Configuration
@EnableScheduling
@Profile("!test")
public class OrderSchedulingConfig {
}
