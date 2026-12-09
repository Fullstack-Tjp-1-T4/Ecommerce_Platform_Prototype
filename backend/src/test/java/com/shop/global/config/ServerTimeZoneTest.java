package com.shop.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.TimeZone;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.StandardEnvironment;

/** 서버 시간대 고정 (JVM 기본 시간대가 UTC인 서버에서 시작해도 Asia/Seoul) */
class ServerTimeZoneTest {

    private static final ZoneId UTC = ZoneId.of("UTC");

    /** 다른 테스트에 영향이 없게 원래대로(Asia/Seoul) 돌려 둔다 */
    @AfterEach
    void restore() {
        ServerTimeZone.apply();
    }

    @Test
    @DisplayName("기본 시간대가 UTC여도 스프링 시작 단계(EnvironmentPostProcessor)에서 Asia/Seoul로 바뀐다")
    void postProcessorFixesDefaultTimeZone() {
        TimeZone.setDefault(TimeZone.getTimeZone(UTC));

        new ServerTimeZoneEnvironmentPostProcessor()
                .postProcessEnvironment(new StandardEnvironment(), new SpringApplication());

        assertThat(TimeZone.getDefault().getID()).isEqualTo("Asia/Seoul");
        LocalDateTime defaultZoneNow = LocalDateTime.now(Clock.systemDefaultZone());
        LocalDateTime seoulNow = LocalDateTime.now(Clock.system(ServerTimeZone.ZONE));
        assertThat(Duration.between(defaultZoneNow, seoulNow).abs())
                .isLessThan(Duration.ofSeconds(5));
    }

    @Test
    @DisplayName("Clock 빈은 JVM 기본 시간대와 상관없이 Asia/Seoul")
    void clockIsSeoulEvenWhenDefaultIsUtc() {
        TimeZone.setDefault(TimeZone.getTimeZone(UTC));

        Clock clock = new ClockConfig().clock();

        assertThat(clock.getZone()).isEqualTo(ZoneId.of("Asia/Seoul"));
        // 한국 시각 = UTC + 9시간
        LocalDateTime utcNow = LocalDateTime.now(Clock.system(UTC));
        assertThat(Duration.between(utcNow.plusHours(9), LocalDateTime.now(clock)).abs())
                .isLessThan(Duration.ofSeconds(5));
    }
}
