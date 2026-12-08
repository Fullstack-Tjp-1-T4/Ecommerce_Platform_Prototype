package com.shop.global.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** application.yml의 app.cors.allowed-origins = CORS_ALLOWED_ORIGINS (쉼표 구분, 기본 http://localhost:5173) */
@ConfigurationProperties(prefix = "app.cors")
public record CorsProperties(List<String> allowedOrigins) {
}
