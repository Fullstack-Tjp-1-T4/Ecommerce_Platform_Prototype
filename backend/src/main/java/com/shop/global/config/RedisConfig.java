package com.shop.global.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Redis 설정 (app.token-store=redis 일 때만 사용).
 * 접속 정보는 application.yml의 spring.data.redis.* (REDIS_HOST, REDIS_PORT).
 * memory 모드에서는 Redis에 접속하지 않으므로 Redis가 없어도 서버가 뜬다.
 */
@Configuration
@ConditionalOnProperty(name = "app.token-store", havingValue = "redis")
public class RedisConfig {

    @Bean
    public StringRedisTemplate stringRedisTemplate(RedisConnectionFactory connectionFactory) {
        return new StringRedisTemplate(connectionFactory);
    }
}
