package com.shop.global.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * 스프링이 시작될 때(빈을 만들기 전) JVM 기본 시간대를 Asia/Seoul로 고정한다.
 * main()을 거치지 않는 @SpringBootTest에서도 실행된다. (META-INF/spring.factories에 등록)
 */
public class ServerTimeZoneEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        ServerTimeZone.apply();
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
