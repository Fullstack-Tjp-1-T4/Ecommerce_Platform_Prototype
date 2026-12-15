package com.shop.domain.member.oauth;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class GoogleOAuthConfig {

    /** 구글 OAuth 클라이언트. 연결 3초·읽기 5초 제한 */
    @Bean
    public GoogleOAuthClient googleOAuthClient(RestClient.Builder restClientBuilder, GoogleOAuthProperties properties,
                                               ObjectMapper objectMapper) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.connectTimeout());
        requestFactory.setReadTimeout(properties.readTimeout());
        return new GoogleOAuthClient(restClientBuilder.requestFactory(requestFactory), properties, objectMapper);
    }
}
