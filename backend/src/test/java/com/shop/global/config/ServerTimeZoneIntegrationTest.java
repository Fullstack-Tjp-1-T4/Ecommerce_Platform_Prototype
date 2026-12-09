package com.shop.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.TimeZone;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;

/**
 * 서버를 띄웠을 때 시간대가 모두 Asia/Seoul인지.
 * CI(UTC)나 ./gradlew test -Duser.timezone=UTC 처럼 UTC 서버에서 돌려도 통과해야 한다.
 */
@SpringBootTest
@ActiveProfiles("test")
class ServerTimeZoneIntegrationTest {

    @Autowired
    Clock clock;

    @Autowired
    Environment environment;

    @Test
    @DisplayName("JVM 기본 시간대·Clock이 Asia/Seoul이고, 기본 시간대 시계와 Clock 시각이 같은 한국 시각")
    void sameKoreanTime() {
        assertThat(TimeZone.getDefault().getID()).isEqualTo("Asia/Seoul");
        assertThat(clock.getZone()).isEqualTo(ZoneId.of("Asia/Seoul"));

        LocalDateTime systemNow = LocalDateTime.now(Clock.systemDefaultZone());
        LocalDateTime clockNow = LocalDateTime.now(clock);
        LocalDateTime koreaNow = LocalDateTime.now(Clock.system(ZoneId.of("Asia/Seoul")));
        assertThat(Duration.between(systemNow, clockNow).abs()).isLessThan(Duration.ofSeconds(5));
        assertThat(Duration.between(koreaNow, clockNow).abs()).isLessThan(Duration.ofSeconds(5));
    }

    @Test
    @DisplayName("DB(hibernate.jdbc.time_zone)·JSON(jackson) 시간대도 Asia/Seoul")
    void jpaAndJacksonTimeZone() {
        assertThat(environment.getProperty("spring.jpa.properties.hibernate.jdbc.time_zone")).isEqualTo("Asia/Seoul");
        assertThat(environment.getProperty("spring.jackson.time-zone")).isEqualTo("Asia/Seoul");
    }

    @Test
    @DisplayName("MySQL 접속 주소(기본값·.env.example)에 serverTimezone=Asia/Seoul이 들어 있다")
    void mysqlUrlHasServerTimezone() throws Exception {
        assertThat(Files.readString(Path.of("src/main/resources/application.yml")))
                .contains("serverTimezone=Asia/Seoul");
        String dbUrlLine = Files.readAllLines(Path.of(".env.example")).stream()
                .filter(line -> line.startsWith("DB_URL="))
                .findFirst()
                .orElseThrow();
        assertThat(dbUrlLine).contains("serverTimezone=Asia/Seoul");
    }
}
