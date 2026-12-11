package com.shop.domain.external.client.discogs;

import com.shop.domain.external.client.RequestRateLimiter;
import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class DiscogsConfig {

    /** Discogs 클라이언트. 연결 3초·읽기 5초 제한과 분당 요청 수 제한을 여기서 건다. */
    @Bean
    public DiscogsProductClient discogsProductClient(RestClient.Builder restClientBuilder,
                                                     DiscogsProperties properties, Clock clock) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.connectTimeout());
        requestFactory.setReadTimeout(properties.readTimeout());
        RequestRateLimiter rateLimiter =
                new RequestRateLimiter(properties.requestsPerMinute(), Duration.ofMinutes(1), clock);
        return new DiscogsProductClient(restClientBuilder.requestFactory(requestFactory), properties, rateLimiter);
    }
}
