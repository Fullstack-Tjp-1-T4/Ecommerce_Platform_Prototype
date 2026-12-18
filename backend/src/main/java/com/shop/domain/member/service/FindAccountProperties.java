package com.shop.domain.member.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 계정 찾기 횟수 제한 (app.find-account). 같은 IP에서 첫 요청부터 window 동안 maxRequests번까지 */
@ConfigurationProperties(prefix = "app.find-account")
public record FindAccountProperties(int maxRequests, Duration window) {
}
