package com.shop.domain.payment.client;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 토스페이먼츠 설정 (application.yml의 app.toss).
 * secretKey는 backend/.env의 TOSS_SECRET_KEY에서 읽는다. 비어 있어도 서버는 뜨고, 결제 승인·취소를 부를 때 에러가 난다.
 * 테스트 시크릿 키는 토스페이먼츠 개발자센터 → API 키 메뉴에서 확인한다. (키 값은 코드·깃에 넣지 않는다)
 * 프론트의 클라이언트 키와 같은 세트를 써야 한다. 주문서형·결제창형은 gck/gsk, 결제창(구버전)·API 개별 연동은 ck/sk 세트이고,
 * 세트가 다르거나 테스트·라이브 키를 섞으면 토스가 INVALID_API_KEY 또는 UNAUTHORIZED_KEY로 거절한다.
 */
@ConfigurationProperties(prefix = "app.toss")
public record TossPaymentsProperties(
        String secretKey,
        @DefaultValue("https://api.tosspayments.com") String baseUrl,
        @DefaultValue("5s") Duration connectTimeout,
        @DefaultValue("30s") Duration readTimeout) {

    public boolean hasSecretKey() {
        return secretKey != null && !secretKey.isBlank();
    }

    /** 로그에 시크릿 키가 찍히지 않게 가린다. */
    @Override
    public String toString() {
        return "TossPaymentsProperties[secretKey=" + (hasSecretKey() ? "****" : "(비어 있음)")
                + ", baseUrl=" + baseUrl + ", connectTimeout=" + connectTimeout + ", readTimeout=" + readTimeout + "]";
    }
}
