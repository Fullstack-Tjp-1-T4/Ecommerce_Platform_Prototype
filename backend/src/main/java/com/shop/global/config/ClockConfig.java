package com.shop.global.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 현재 시각. 테스트에서 시간을 바꿔 볼 수 있도록 Clock을 주입받아 쓴다.
 * 새 코드는 LocalDateTime.now() 대신 LocalDateTime.now(clock)을 쓴다.
 * 시간대는 JVM 기본값에 기대지 않고 Asia/Seoul로 고정한다 (ServerTimeZone).
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.system(ServerTimeZone.ZONE);
    }
}
