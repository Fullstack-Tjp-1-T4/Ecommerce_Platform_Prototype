package com.shop.domain.payment.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class TossPaymentsConfig {

    /**
     * 토스 API 클라이언트. 연결·응답 시간 제한(app.toss.connect-timeout / read-timeout)을 여기서 건다.
     * 응답이 너무 늦으면 NETWORK_ERROR로 끝내고, 결제 승인이었다면 롤백 후 취소 API로 정리한다.
     */
    @Bean
    public TossPaymentsClient tossPaymentsClient(RestClient.Builder restClientBuilder,
                                                 TossPaymentsProperties properties, ObjectMapper objectMapper) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.connectTimeout());
        requestFactory.setReadTimeout(properties.readTimeout());
        return new TossPaymentsClient(restClientBuilder.requestFactory(requestFactory), properties, objectMapper);
    }
}
