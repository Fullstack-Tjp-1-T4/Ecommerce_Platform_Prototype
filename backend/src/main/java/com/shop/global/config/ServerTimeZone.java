package com.shop.global.config;

import java.time.ZoneId;
import java.util.TimeZone;

/**
 * 서버 시간대는 한국 시간(Asia/Seoul)으로 고정한다.
 * 배포 서버·CI가 UTC여도 LocalDateTime.now()와 주입받은 Clock이 같은 한국 시각을 돌려준다.
 * (공동구매 모집 기간·마감 시각 등 DB에 저장된 LocalDateTime은 모두 한국 시각 기준)
 *
 * 적용 위치 두 곳:
 * - ShopApplication.main() 맨 처음: 로그·스프링 시작 전에 바로 적용
 * - ServerTimeZoneEnvironmentPostProcessor: main()을 거치지 않는 테스트(@SpringBootTest)에서도 적용
 */
public final class ServerTimeZone {

    public static final String ID = "Asia/Seoul";
    public static final ZoneId ZONE = ZoneId.of(ID);

    private ServerTimeZone() {
    }

    /** JVM 기본 시간대를 Asia/Seoul로 바꾼다 (여러 번 불러도 같음) */
    public static void apply() {
        TimeZone.setDefault(TimeZone.getTimeZone(ZONE));
    }
}
