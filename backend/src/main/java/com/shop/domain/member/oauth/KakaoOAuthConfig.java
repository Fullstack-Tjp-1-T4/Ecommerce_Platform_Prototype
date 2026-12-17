package com.shop.domain.member.oauth;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class KakaoOAuthConfig {

    /** 카카오 OAuth 클라이언트. 연결 3초·읽기 5초 제한 */
    @Bean
    public KakaoOAuthClient kakaoOAuthClient(RestClient.Builder restClientBuilder, KakaoOAuthProperties properties,
                                               ObjectMapper objectMapper) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.connectTimeout());
        requestFactory.setReadTimeout(properties.readTimeout());
        return new KakaoOAuthClient(restClientBuilder.requestFactory(requestFactory), properties, objectMapper);
    }
}
