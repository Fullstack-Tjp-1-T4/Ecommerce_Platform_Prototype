package com.shop.global.jwt;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** application.yml의 app.jwt.* 값 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
        String secret,
        Duration accessTokenValidity,
        Duration refreshTokenValidity,
        /** "로그인 상태 유지"를 체크하고 로그인했을 때의 Refresh Token 유효 기간 */
        Duration refreshTokenRememberValidity
) {
}
