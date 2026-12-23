package com.shop.global.customs;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 개인통관고유부호 암호화 설정 (app.customs-code).
 *
 * @param publicKey               RSA 공개키 (X.509 SPKI DER, Base64 한 줄). 운영은 환경변수 CUSTOMS_CODE_PUBLIC_KEY 필수
 * @param privateKey              RSA 개인키 (PKCS#8 DER, Base64 한 줄). 비워도 서버는 뜨고 원문 읽기만 안 된다
 * @param nonProductionPublicKeys 저장소에 공개된 개발·테스트용 키쌍의 공개키. 운영(prod)에서 이 키쌍을 쓰면 서버 시작을 거부한다
 */
@ConfigurationProperties("app.customs-code")
public record CustomsCodeProperties(
        String publicKey,
        String privateKey,
        @DefaultValue List<String> nonProductionPublicKeys) {

    @Override
    public String toString() {
        return "CustomsCodeProperties[publicKey=****, privateKey=****, nonProductionPublicKeys="
                + nonProductionPublicKeys.size() + "개]";
    }
}
