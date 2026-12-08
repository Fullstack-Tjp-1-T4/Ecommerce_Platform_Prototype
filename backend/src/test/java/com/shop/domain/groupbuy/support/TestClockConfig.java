package com.shop.domain.groupbuy.support;

import com.shop.support.MutableClock;
import java.time.Instant;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * 상품·공동구매·장바구니 통합 테스트가 함께 쓰는 시계.
 * 같은 설정을 @Import하면 Spring 컨텍스트 하나를 공유해 테스트가 빨라진다.
 * MutableClock은 되돌릴 수 없어 앞 테스트에서 보낸 시간이 남으므로,
 * 테스트 데이터의 시각은 항상 LocalDateTime.now(clock) 기준으로 만든다.
 */
@TestConfiguration
public class TestClockConfig {

    @Bean
    @Primary
    public MutableClock testClock() {
        return new MutableClock(Instant.parse("2026-12-07T00:00:00Z"));
    }
}
